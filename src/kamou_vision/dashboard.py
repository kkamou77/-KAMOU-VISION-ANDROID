"""Génération d'un tableau de bord HTML local, statique et en lecture seule."""
from __future__ import annotations

from datetime import datetime, timezone
from html import escape
from pathlib import Path

from kamou_vision.applications import Application, ApplicationStatus, ApplicationTracker

_LABELS = {
    ApplicationStatus.TO_PREPARE: "À préparer",
    ApplicationStatus.SENT: "Envoyée",
    ApplicationStatus.FOLLOW_UP: "Relance à faire",
    ApplicationStatus.INTERVIEW: "Entretien",
    ApplicationStatus.ACCEPTED: "Acceptée",
    ApplicationStatus.REJECTED: "Refusée",
    ApplicationStatus.WITHDRAWN: "Retirée",
    ApplicationStatus.NO_RESPONSE: "Sans réponse",
}


def _date(value: datetime | None) -> str:
    if value is None:
        return "—"
    return value.astimezone(timezone.utc).strftime("%d/%m/%Y %H:%M UTC")


def _row(item: Application) -> str:
    return "<tr>" + "".join((
        f"<td>{escape(item.employer_name)}</td>",
        f"<td>{escape(item.role)}</td>",
        f"<td>{escape(_LABELS[item.status])}</td>",
        f"<td>{escape(_date(item.sent_at))}</td>",
        f"<td>{escape(_date(item.next_follow_up_at))}</td>",
        f'<td><a rel="noopener noreferrer" href="{escape(item.source_url, quote=True)}">Voir l’offre</a></td>',
    )) + "</tr>"


def render_dashboard(tracker: ApplicationTracker, *, now: datetime | None = None) -> str:
    """Construit une page autonome; aucune donnée n'est envoyée sur Internet."""
    current = now or datetime.now(timezone.utc)
    if current.tzinfo is None:
        raise ValueError("now doit inclure un fuseau horaire")
    items = tracker.list()
    counts = tracker.summary()
    due = tracker.due_follow_ups(current)
    cards = "".join(
        f'<article class="metric"><span>{escape(_LABELS.get(status, status.value))}</span><strong>{counts[status.value]}</strong></article>'
        for status in ApplicationStatus
    )
    if not items:
        table_body = '<tr><td colspan="6" class="empty">Aucune candidature enregistrée.</td></tr>'
    else:
        table_body = "".join(_row(x) for x in sorted(items, key=lambda x: x.created_at, reverse=True))
    due_rows = "".join(
        f"<li><strong>{escape(x.employer_name)}</strong> — {escape(x.role)} · échéance {_date(x.next_follow_up_at)}</li>"
        for x in due
    ) or "<li>Aucune relance échue.</li>"
    return f'''<!doctype html>
<html lang="fr"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'unsafe-inline'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'">
<title>KAMOU VISION — Tableau de bord</title>
<style>
:root{{font-family:system-ui,sans-serif;color:#172033;background:#f4f6fa}}body{{margin:0;padding:24px}}main{{max-width:1180px;margin:auto}}h1{{margin-bottom:4px}}.muted{{color:#596579}}.metrics{{display:grid;grid-template-columns:repeat(auto-fit,minmax(130px,1fr));gap:12px;margin:24px 0}}.metric,section{{background:white;border:1px solid #dce2eb;border-radius:12px;padding:16px}}.metric span{{display:block;color:#596579;font-size:13px}}.metric strong{{font-size:28px}}.table-wrap{{overflow-x:auto}}table{{border-collapse:collapse;width:100%;min-width:760px}}th,td{{padding:12px;text-align:left;border-bottom:1px solid #e7ebf1}}th{{font-size:13px;color:#596579}}.empty{{text-align:center;color:#596579;padding:28px}}a{{color:#174ea6}}footer{{margin-top:22px;font-size:12px;color:#596579}}@media(max-width:600px){{body{{padding:14px}}}}
</style></head><body><main>
<h1>KAMOU VISION</h1><div class="muted">Suivi local des candidatures · Généré le {_date(current)}</div>
<div class="metrics"><article class="metric"><span>Total des candidatures</span><strong>{counts['TOTAL']}</strong></article>{cards}</div>
<section><h2>Relances à effectuer</h2><ul>{due_rows}</ul></section>
<section style="margin-top:16px"><h2>Historique des candidatures</h2><div class="table-wrap"><table><thead><tr><th>Employeur</th><th>Poste</th><th>Statut</th><th>Envoyée le</th><th>Relance prévue</th><th>Source</th></tr></thead><tbody>{table_body}</tbody></table></div></section>
<footer>Tableau de bord statique en lecture seule. Les données restent dans le fichier local configuré. Aucune candidature ni relance n’est envoyée automatiquement.</footer>
</main></body></html>'''


def write_dashboard(tracker: ApplicationTracker, output: str | Path, *, now: datetime | None = None) -> Path:
    """Écrit le tableau de bord HTML sur le disque local."""
    destination = Path(output)
    destination.parent.mkdir(parents=True, exist_ok=True)
    content = render_dashboard(tracker, now=now)
    destination.write_text(content, encoding="utf-8")
    return destination
