from datetime import datetime, timezone

from kamou_vision.dossiers.batch import build_employer_dossiers
from kamou_vision.opportunities.intake import import_records
from kamou_vision.domain.evidence import Claim, AssessmentStatus

NOW = datetime(2026, 11, 26, 12, tzinfo=timezone.utc)


def rows():
    return [
        {"source_id": "it_min_lavoro_flussi", "employer_name": "Edilizia Alfa Srl", "title": "Muratore", "location": "Milano", "url": "https://lavoro.gov.it/jobs/1"},
        {"source_id": "it_min_lavoro_flussi", "employer_name": "  EDILIZIA   ALFA srl ", "title": "Carpentiere", "location": "Torino", "url": "https://lavoro.gov.it/jobs/2"},
        {"source_id": "it_min_lavoro_flussi", "employer_name": "Impresa Beta Spa", "title": "Ferraiolo", "location": "Brescia", "url": "https://lavoro.gov.it/jobs/3"},
    ]


def test_groups_offers_by_normalized_employer_name_and_keeps_all_offers():
    report = import_records(rows(), observed_at=NOW)
    payload = build_employer_dossiers(report, now=NOW)
    assert payload["employer_count"] == 2
    assert payload["offers_grouped_count"] == 3
    alpha = next(item for item in payload["dossiers"] if item["company"]["name"] == "Edilizia Alfa Srl")
    assert len(alpha["offers"]) == 2


def test_listing_portal_domain_is_not_promoted_to_employer_official_domain():
    payload = build_employer_dossiers(import_records(rows(), observed_at=NOW), now=NOW)
    for dossier in payload["dossiers"]:
        assert dossier["company"]["official_domain"] is None
        assert dossier["assessments"]
        assert all(item["status"] == AssessmentStatus.UNKNOWN.value for item in dossier["assessments"])


def test_dossier_ids_are_stable_and_deterministic():
    report = import_records(rows(), observed_at=NOW)
    first = build_employer_dossiers(report, now=NOW)
    second = build_employer_dossiers(report, now=NOW)
    assert [x["dossier_id"] for x in first["dossiers"]] == [x["dossier_id"] for x in second["dossiers"]]


def test_no_imported_offers_produces_empty_report():
    payload = build_employer_dossiers(import_records([], observed_at=NOW), now=NOW)
    assert payload["employer_count"] == 0
    assert payload["offers_grouped_count"] == 0


def test_attach_evidence_only_to_matching_company_and_claim():
    from kamou_vision.dossiers.batch import attach_company_evidence
    payload = build_employer_dossiers(import_records(rows(), observed_at=NOW), now=NOW)
    alpha = next(item for item in payload["dossiers"] if item["company"]["name"] == "Edilizia Alfa Srl")
    records = [{
        "dossier_id": alpha["dossier_id"],
        "company": {
            "name": " EDILIZIA alfa SRL ", "official_domain": "alfa.example",
            "domain_validation": {
                "status": "human_validated", "source_url": "https://registroimprese.it/azienda/alfa",
                "reviewer": "operateur", "rationale": "Domaine recoupé avec les coordonnées officielles de l'entreprise.",
                "reviewed_at": NOW.isoformat(),
            },
        },
        "evidence": [{
            "claim": "non_eu_recruitment", "source_url": "https://alfa.example/careers",
            "grade": "officiel_entreprise", "collected_at": NOW.isoformat(),
            "excerpt": "Recruitment information for non-EU applicants.",
            "http_status": 200, "content_type": "text/html",
        }],
    }]
    updated = attach_company_evidence(payload, records, now=NOW)
    alpha = next(item for item in updated["dossiers"] if item["dossier_id"] == alpha["dossier_id"])
    states = {item["claim"]: item["status"] for item in alpha["assessments"]}
    assert states["non_eu_recruitment"] == "CONFIRMEE"
    assert states["employer_permit_support"] == "INCONNU"
    assert alpha["company"]["official_domain"] == "alfa.example"


def test_attach_evidence_rejects_wrong_company_for_target_dossier():
    import pytest
    from kamou_vision.dossiers.batch import attach_company_evidence
    payload = build_employer_dossiers(import_records(rows(), observed_at=NOW), now=NOW)
    target = payload["dossiers"][0]
    with pytest.raises(ValueError, match="ne correspond pas"):
        attach_company_evidence(payload, [{
            "dossier_id": target["dossier_id"],
            "company": {"name": "Une autre société", "official_domain": "other.example"},
            "evidence": [],
        }], now=NOW)


def test_attach_evidence_rejects_unknown_dossier_id():
    import pytest
    from kamou_vision.dossiers.batch import attach_company_evidence
    payload = build_employer_dossiers(import_records(rows(), observed_at=NOW), now=NOW)
    with pytest.raises(ValueError, match="dossier_id inconnu"):
        attach_company_evidence(payload, [{
            "dossier_id": "not-a-real-dossier", "company": {"name": "Edilizia Alfa Srl"}, "evidence": [],
        }], now=NOW)


def test_unvalidated_domain_candidate_cannot_confirm_employer_evidence():
    from kamou_vision.dossiers.batch import attach_company_evidence
    payload = build_employer_dossiers(import_records(rows(), observed_at=NOW), now=NOW)
    alpha = next(item for item in payload["dossiers"] if item["company"]["name"] == "Edilizia Alfa Srl")
    updated = attach_company_evidence(payload, [{
        "dossier_id": alpha["dossier_id"],
        "company": {"name": "Edilizia Alfa Srl", "official_domain": "alfa.example"},
        "evidence": [{
            "claim": "non_eu_recruitment", "source_url": "https://alfa.example/careers",
            "grade": "officiel_entreprise", "collected_at": NOW.isoformat(),
            "excerpt": "Recruitment information for non-EU applicants.",
            "http_status": 200, "content_type": "text/html",
        }],
    }], now=NOW)
    alpha = next(item for item in updated["dossiers"] if item["dossier_id"] == alpha["dossier_id"])
    states = {item["claim"]: item["status"] for item in alpha["assessments"]}
    assert alpha["company"]["official_domain"] is None
    assert alpha["company"]["domain_validation"]["status"] == "candidate_not_validated"
    assert states["non_eu_recruitment"] != "CONFIRMEE"


def test_domain_human_validation_requires_auditable_https_metadata():
    import pytest
    from kamou_vision.dossiers.batch import attach_company_evidence
    payload = build_employer_dossiers(import_records(rows(), observed_at=NOW), now=NOW)
    alpha = next(item for item in payload["dossiers"] if item["company"]["name"] == "Edilizia Alfa Srl")
    with pytest.raises(ValueError, match="validation du domaine incomplète"):
        attach_company_evidence(payload, [{
            "dossier_id": alpha["dossier_id"],
            "company": {"name": "Edilizia Alfa Srl", "official_domain": "alfa.example",
                        "domain_validation": {"status": "human_validated"}},
            "evidence": [],
        }], now=NOW)


def test_offer_source_audit_marks_listing_portal_as_unverified_without_official_domain():
    from kamou_vision.dossiers.offer_audit import audit_dossier_offer_sources
    payload = build_employer_dossiers(import_records(rows(), observed_at=NOW), now=NOW)
    audited = audit_dossier_offer_sources(payload)
    alpha = next(item for item in audited["dossiers"] if item["company"]["name"] == "Edilizia Alfa Srl")
    assert all(item["publication_host"] == "lavoro.gov.it" for item in alpha["offers"])
    assert all(item["publication_origin"] == "ORIGINE_NON_VERIFIEE" for item in alpha["offers"])
    assert alpha["offer_source_audit"]["unverified_origin_count"] == 2


def test_offer_source_audit_distinguishes_reference_domain_from_external_portal():
    from kamou_vision.dossiers.offer_audit import audit_dossier_offer_sources
    payload = build_employer_dossiers(import_records(rows(), observed_at=NOW), now=NOW)
    alpha = next(item for item in payload["dossiers"] if item["company"]["name"] == "Edilizia Alfa Srl")
    alpha["company"]["official_domain"] = "edilizia-alfa.example"
    alpha["offers"].append({
        "url": "https://careers.edilizia-alfa.example/jobs/3",
        "title": "Carpentiere",
    })
    audited = audit_dossier_offer_sources(payload)
    alpha = next(item for item in audited["dossiers"] if item["company"]["name"] == "Edilizia Alfa Srl")
    origins = {item["publication_origin"] for item in alpha["offers"]}
    assert origins == {"DOMAINE_EXTERNE", "MEME_DOMAINE_REFERENCE"}
    assert alpha["offer_source_audit"]["same_domain_reference_count"] == 1
    assert alpha["offer_source_audit"]["external_domain_count"] == 2


def test_offer_source_audit_rejects_invalid_offer_url():
    import pytest
    from kamou_vision.dossiers.offer_audit import audit_dossier_offer_sources
    payload = build_employer_dossiers(import_records(rows(), observed_at=NOW), now=NOW)
    payload["dossiers"][0]["offers"][0]["url"] = "http://insecure.example/job"
    with pytest.raises(ValueError, match="URL d'annonce invalide"):
        audit_dossier_offer_sources(payload)


def test_company_name_variants_are_flagged_for_review_but_never_merged():
    rows_with_variants = [
        {"source_id": "it_min_lavoro_flussi", "employer_name": "Edilizia Alfa Srl", "title": "Muratore", "location": "Milano", "url": "https://lavoro.gov.it/jobs/11"},
        {"source_id": "it_min_lavoro_flussi", "employer_name": "Edilizia Alfa S.R.L.", "title": "Carpentiere", "location": "Torino", "url": "https://lavoro.gov.it/jobs/12"},
    ]
    payload = build_employer_dossiers(import_records(rows_with_variants, observed_at=NOW), now=NOW)
    assert payload["employer_count"] == 2
    assert len(payload["identity_match_review"]) == 1
    match = payload["identity_match_review"][0]
    assert match["exact_after_legal_suffix_normalization"] is True
    assert match["review_status"] == "A_EXAMINER"
    assert match["automatic_merge"] is False


def test_similar_but_different_business_names_are_not_proposed_as_duplicates():
    from kamou_vision.dossiers.identity import compare_company_names
    result = compare_company_names("Alfa Costruzioni Srl", "Alfa Trasporti Srl")
    assert result["review_status"] == "PAS_DE_CORRESPONDANCE_PROBABLE"
    assert result["automatic_merge"] is False


def test_company_name_normalization_handles_accents_and_punctuation():
    from kamou_vision.dossiers.identity import normalize_company_name
    assert normalize_company_name("ÉDILIZIA-ALFA S.R.L.", strip_legal_suffix=True) == "edilizia alfa"


def test_company_profiles_identical_vat_are_flagged_but_not_merged():
    from kamou_vision.dossiers.identity import compare_company_profiles
    result = compare_company_profiles(
        {"name": "Edilizia Alfa Srl", "country_code": "IT", "vat_id": "IT 01234567890"},
        {"name": "Alfa Costruzioni", "country_code": "IT", "vat_id": "IT01234567890"},
    )
    assert result["identity_status"] == "IDENTIFIANT_IDENTIQUE_A_CONTROLER"
    assert result["vat_match"] is True
    assert result["automatic_merge"] is False


def test_conflicting_legal_identifiers_block_identity_assumption():
    from kamou_vision.dossiers.identity import compare_company_profiles
    result = compare_company_profiles(
        {"name": "Edilizia Alfa Srl", "country_code": "IT", "registration_number": "MI-123"},
        {"name": "Edilizia Alfa S.R.L.", "country_code": "IT", "registration_number": "MI-999"},
    )
    assert result["identity_status"] == "IDENTIFIANTS_CONTRADICTOIRES"
    assert result["automatic_merge"] is False


def test_shared_address_or_domain_is_not_legal_identity_proof():
    from kamou_vision.dossiers.identity import compare_company_profiles
    result = compare_company_profiles(
        {"name": "Edilizia Alfa Srl", "country_code": "IT", "address": "Via Roma 10, Milano", "official_domain": "alfa.example"},
        {"name": "Edilizia Alfa S.R.L.", "country_code": "IT", "address": "Via Roma 10 Milano", "official_domain": "alfa.example"},
    )
    assert result["identity_status"] == "NOM_A_EXAMINER"
    assert result["address_match"] is True
    assert result["domain_match"] is True
    assert result["automatic_merge"] is False


def test_country_difference_is_flagged_for_manual_review():
    from kamou_vision.dossiers.identity import compare_company_profiles
    result = compare_company_profiles(
        {"name": "Alfa Srl", "country_code": "IT"},
        {"name": "Alfa Srl", "country_code": "FR"},
    )
    assert result["identity_status"] == "PAYS_DIFFERENTS_A_CONTROLER"
    assert result["automatic_merge"] is False
