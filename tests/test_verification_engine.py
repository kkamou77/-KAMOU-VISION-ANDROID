from datetime import datetime, timezone, timedelta
import pytest
from kamou_vision.domain.evidence import AssessmentStatus, Claim, Evidence, EvidenceGrade
from kamou_vision.verification.engine import VerificationEngine

NOW = datetime(2026, 11, 26, 14, 0, tzinfo=timezone.utc)

def proof(claim, grade, *, url="https://company.example/jobs", status=200,
          content_type="text/html; charset=utf-8", supports=True, age=0):
    return Evidence(claim, url, grade, NOW - timedelta(days=age), "Extrait source vérifiable",
                    status, content_type, "Source test", supports)

def test_no_evidence_is_unknown():
    result = VerificationEngine().assess_claim(Claim.SENEGAL_CANDIDATE, [], now=NOW)
    assert result.status == AssessmentStatus.UNKNOWN

def test_government_evidence_confirms_legal_existence():
    item = proof(Claim.LEGAL_EXISTENCE, EvidenceGrade.OFFICIAL_GOVERNMENT,
                 url="https://registry.gov.example/company/123")
    assert VerificationEngine().assess_claim(Claim.LEGAL_EXISTENCE, [item], now=NOW).status == AssessmentStatus.CONFIRMED

def test_linkedin_or_third_party_cannot_confirm_senegal_recruitment():
    item = proof(Claim.SENEGAL_CANDIDATE, EvidenceGrade.THIRD_PARTY)
    result = VerificationEngine().assess_claim(Claim.SENEGAL_CANDIDATE, [item], now=NOW)
    assert result.status == AssessmentStatus.TO_CONFIRM

def test_visa_page_does_not_confirm_senegal_recruitment():
    item = proof(Claim.WORK_AUTHORIZATION, EvidenceGrade.OFFICIAL_GOVERNMENT,
                 url="https://esteri.gov.example/visa")
    result = VerificationEngine().assess_claim(Claim.SENEGAL_CANDIDATE, [item], now=NOW)
    assert result.status == AssessmentStatus.UNKNOWN

def test_failed_http_response_is_not_evidence():
    item = proof(Claim.SENEGAL_CANDIDATE, EvidenceGrade.OFFICIAL_EMPLOYER, status=404)
    assert VerificationEngine().assess_claim(Claim.SENEGAL_CANDIDATE, [item], now=NOW).status == AssessmentStatus.TO_CONFIRM

def test_binary_pdf_is_not_accepted_as_textual_proof():
    item = proof(Claim.SENEGAL_CANDIDATE, EvidenceGrade.OFFICIAL_EMPLOYER,
                 content_type="application/pdf")
    assert VerificationEngine().assess_claim(Claim.SENEGAL_CANDIDATE, [item], now=NOW).status == AssessmentStatus.TO_CONFIRM

def test_domain_claim_requires_source_on_declared_domain():
    item = proof(Claim.OFFICIAL_DOMAIN, EvidenceGrade.OFFICIAL_EMPLOYER,
                 url="https://impostor.example/about")
    result = VerificationEngine().assess_claim(Claim.OFFICIAL_DOMAIN, [item],
                                               official_domain="company.example", now=NOW)
    assert result.status == AssessmentStatus.TO_CONFIRM

def test_explicit_employer_refusal_can_mark_claim_unsuitable():
    item = proof(Claim.SENEGAL_CANDIDATE, EvidenceGrade.OFFICIAL_EMPLOYER, supports=False)
    result = VerificationEngine().assess_claim(Claim.SENEGAL_CANDIDATE, [item], official_domain="company.example", now=NOW)
    assert result.status == AssessmentStatus.UNSUITABLE

def test_conflicting_admissible_proofs_require_human_review():
    yes = proof(Claim.SENEGAL_CANDIDATE, EvidenceGrade.OFFICIAL_EMPLOYER)
    no = proof(Claim.SENEGAL_CANDIDATE, EvidenceGrade.OFFICIAL_EMPLOYER, supports=False)
    result = VerificationEngine().assess_claim(Claim.SENEGAL_CANDIDATE, [yes, no], official_domain="company.example", now=NOW)
    assert result.status == AssessmentStatus.TO_CONFIRM

def test_future_dated_evidence_is_rejected():
    item = Evidence(Claim.SENEGAL_CANDIDATE, "https://company.example", EvidenceGrade.OFFICIAL_EMPLOYER,
                   NOW + timedelta(days=1), "Extrait", 200, "text/html")
    assert VerificationEngine().assess_claim(Claim.SENEGAL_CANDIDATE, [item], now=NOW).status == AssessmentStatus.TO_CONFIRM

def test_report_never_infers_senegal_acceptance_from_other_claims():
    item = proof(Claim.WORK_AUTHORIZATION, EvidenceGrade.OFFICIAL_GOVERNMENT,
                 url="https://gov.example/visa")
    report = VerificationEngine().build_report([item], now=NOW)
    assert report.for_claim(Claim.WORK_AUTHORIZATION).status == AssessmentStatus.CONFIRMED
    assert report.for_claim(Claim.SENEGAL_CANDIDATE).status == AssessmentStatus.UNKNOWN
    assert report.overall_status == AssessmentStatus.TO_CONFIRM


def test_employer_claim_cannot_be_confirmed_without_declared_official_domain():
    item = proof(Claim.SENEGAL_CANDIDATE, EvidenceGrade.OFFICIAL_EMPLOYER)
    result = VerificationEngine().assess_claim(Claim.SENEGAL_CANDIDATE, [item], now=NOW)
    assert result.status == AssessmentStatus.TO_CONFIRM
    assert "domaine officiel" in result.rationale


def test_employer_claim_requires_evidence_from_declared_domain():
    item = proof(Claim.SENEGAL_CANDIDATE, EvidenceGrade.OFFICIAL_EMPLOYER,
                 url="https://lookalike.example/jobs")
    result = VerificationEngine().assess_claim(
        Claim.SENEGAL_CANDIDATE, [item], official_domain="company.example", now=NOW
    )
    assert result.status == AssessmentStatus.TO_CONFIRM


def test_stale_job_offer_evidence_is_not_confirmed():
    item = proof(Claim.PUBLISHED_OFFER, EvidenceGrade.JOB_AD, age=31)
    result = VerificationEngine().assess_claim(
        Claim.PUBLISHED_OFFER, [item], official_domain="company.example", now=NOW
    )
    assert result.status == AssessmentStatus.TO_CONFIRM


def test_http_evidence_is_rejected_by_default():
    item = proof(Claim.LEGAL_EXISTENCE, EvidenceGrade.OFFICIAL_GOVERNMENT,
                 url="http://registry.gov.example/company/123")
    result = VerificationEngine().assess_claim(Claim.LEGAL_EXISTENCE, [item], now=NOW)
    assert result.status == AssessmentStatus.TO_CONFIRM


def test_government_work_authorization_does_not_prove_employer_permit_support():
    government_page = proof(Claim.WORK_AUTHORIZATION, EvidenceGrade.OFFICIAL_GOVERNMENT,
                            url="https://gov.example/permits")
    result = VerificationEngine().assess_claim(
        Claim.EMPLOYER_PERMIT_SUPPORT, [government_page],
        official_domain="company.example", now=NOW
    )
    assert result.status == AssessmentStatus.UNKNOWN


def test_official_employer_can_confirm_its_own_permit_support_claim():
    item = proof(Claim.EMPLOYER_PERMIT_SUPPORT, EvidenceGrade.OFFICIAL_EMPLOYER)
    result = VerificationEngine().assess_claim(
        Claim.EMPLOYER_PERMIT_SUPPORT, [item],
        official_domain="company.example", now=NOW
    )
    assert result.status == AssessmentStatus.CONFIRMED
