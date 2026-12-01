from datetime import datetime, timezone

import pytest

from kamou_vision.domain.evidence import (
    AssessmentStatus, Claim, ClaimAssessment, Evidence, EvidenceGrade,
)
from kamou_vision.verification.domains import host_is_within_domain, normalize_hostname


@pytest.mark.parametrize("candidate", [
    "https://example.com", "https://www.example.com/path", "jobs.example.com",
])
def test_accepts_exact_domain_and_real_subdomains(candidate):
    assert host_is_within_domain(candidate, "example.com")


@pytest.mark.parametrize("candidate", [
    "https://evil-example.com", "https://example.com.evil.test",
    "https://gouv.fr@evil.example", "https://notgouv.fr", "https://esteri.it.evil.test",
])
def test_rejects_lookalike_domains(candidate):
    assert not host_is_within_domain(candidate, "example.com")


def test_rejects_credentials_and_invalid_hosts():
    assert not host_is_within_domain("https://example.com@evil.test", "example.com")
    assert not host_is_within_domain("not a host", "example.com")


def test_normalizes_case_and_trailing_dot():
    assert normalize_hostname("HTTPS://WWW.Example.COM./jobs") == "www.example.com"


def test_evidence_must_be_traceable_and_nonempty():
    with pytest.raises(ValueError):
        Evidence(Claim.SENEGAL_CANDIDATE, "https://example.com", EvidenceGrade.THIRD_PARTY,
                 datetime.now(timezone.utc), "   ")


def test_confirmed_claim_requires_its_own_evidence():
    with pytest.raises(ValueError):
        ClaimAssessment(Claim.SENEGAL_CANDIDATE, AssessmentStatus.CONFIRMED)


def test_evidence_cannot_be_reused_for_a_different_claim():
    proof = Evidence(Claim.WORK_AUTHORIZATION, "https://example.com/visa",
                     EvidenceGrade.OFFICIAL_GOVERNMENT, datetime.now(timezone.utc),
                     "Official visa conditions")
    with pytest.raises(ValueError):
        ClaimAssessment(Claim.SENEGAL_CANDIDATE, AssessmentStatus.CONFIRMED, (proof,))
