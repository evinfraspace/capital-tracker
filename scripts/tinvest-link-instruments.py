#!/usr/bin/env python3
"""
Create CapitalTracker instruments from a T-Invest anonymized discovery export
and link each unresolved instrumentUid.

Typical usage (dry-run first):

  py -3 scripts/tinvest-link-instruments.py ^
    --export "C:\\Users\\Evgeniy\\Downloads\\export (1).json"

Apply against a running app:

  py -3 scripts/tinvest-link-instruments.py ^
    --export "C:\\Users\\Evgeniy\\Downloads\\export (1).json" ^
    --apply --base-url http://localhost:8080

Idempotent: existing (ticker, currency) instruments are reused; already-linked
UIDs that conflict are reported. Same ticker+currency with multiple UIDs
(e.g. CNYRUB_TOM CNGD/CETS) creates one instrument and two links.
"""

from __future__ import annotations

import argparse
import json
import sys
import urllib.error
import urllib.request
from collections import Counter
from dataclasses import dataclass
from typing import Any

TYPE_MAP = {
    "share": "STOCK",
    "bond": "BOND",
    "etf": "FUND",
    "currency": "CURRENCY",
}

SUPPORTED_CURRENCIES = {"RUB", "USD", "EUR", "CNY", "GBP"}


@dataclass(frozen=True)
class Candidate:
    instrument_uid: str
    ticker: str
    name: str
    instrument_type: str
    currency: str
    figi: str | None
    position_uid: str | None
    class_code: str | None
    fetch_status: str | None
    operation_count: int


def normalize_currency(raw: str | None) -> str:
    if not raw or not str(raw).strip():
        return "RUB"
    cur = str(raw).strip().upper()
    if cur not in SUPPORTED_CURRENCIES:
        raise ValueError(f"Unsupported currency for CapitalTracker MVP: {raw!r}")
    return cur


def normalize_ticker(raw: str) -> str:
    ticker = raw.strip()
    if ticker.endswith("@"):
        return ticker[:-1].upper() + "@"
    return ticker.upper()


def map_type(api_type: str | None, class_code: str | None, ticker: str) -> str:
    if api_type:
        mapped = TYPE_MAP.get(api_type.lower())
        if mapped:
            return mapped
    cc = (class_code or "").upper()
    if cc in {"CNGD", "CETS"}:
        return "CURRENCY"
    if cc in {"TQOB", "TQOY", "TQCB"}:
        return "BOND"
    if cc in {"TQTF", "SPBRU"}:
        return "FUND"
    if cc in {"TQBR", "SPBXM", "L01"}:
        return "STOCK"
    if ticker.endswith("_TOM") or ticker in {"USD000UTSTOM", "EUR_RUB__TOM"}:
        return "CURRENCY"
    return "OTHER"


def load_export(path: str) -> tuple[str | None, list[dict[str, Any]]]:
    with open(path, encoding="utf-8") as f:
        data = json.load(f)
    if not isinstance(data, list):
        raise SystemExit("Export must be a JSON array")
    run_id = None
    ops: list[dict[str, Any]] = []
    for row in data:
        if "run" in row and isinstance(row["run"], dict):
            run_id = row["run"].get("runId") or run_id
        elif "operationType" in row:
            ops.append(row)
    return run_id, ops


def collect_candidates(ops: list[dict[str, Any]], *, only_unresolved: bool) -> list[Candidate]:
    target_uids: set[str] = set()
    for op in ops:
        uid = op.get("instrumentUid")
        if not uid or not str(uid).strip():
            continue
        uid = str(uid).strip()
        snap = op.get("discoveredInstrument") if isinstance(op.get("discoveredInstrument"), dict) else {}
        if snap.get("linkedInternalInstrumentId"):
            continue
        if only_unresolved:
            if op.get("mappingStatus") == "UNRESOLVED_INSTRUMENT":
                target_uids.add(uid)
        else:
            target_uids.add(uid)

    by_uid: dict[str, dict[str, Any]] = {
        uid: {
            "ops": 0,
            "ticker": None,
            "name": None,
            "itype": None,
            "currency": None,
            "figi": None,
            "position_uid": None,
            "class_code": None,
            "fetch_status": None,
        }
        for uid in target_uids
    }

    for op in ops:
        uid = op.get("instrumentUid")
        if not uid or str(uid).strip() not in by_uid:
            continue
        uid = str(uid).strip()
        entry = by_uid[uid]
        if only_unresolved:
            if op.get("mappingStatus") == "UNRESOLVED_INSTRUMENT":
                entry["ops"] += 1
        else:
            entry["ops"] += 1

        snap = op.get("discoveredInstrument") if isinstance(op.get("discoveredInstrument"), dict) else {}
        entry["ticker"] = entry["ticker"] or snap.get("ticker") or op.get("ticker")
        entry["name"] = entry["name"] or snap.get("name")
        entry["itype"] = entry["itype"] or snap.get("instrumentType")
        entry["currency"] = (
            entry["currency"]
            or snap.get("currency")
            or op.get("priceCurrency")
            or op.get("paymentCurrency")
        )
        entry["figi"] = entry["figi"] or snap.get("figi") or op.get("figi")
        entry["position_uid"] = entry["position_uid"] or snap.get("positionUid") or op.get("positionUid")
        entry["class_code"] = entry["class_code"] or snap.get("classCode") or op.get("classCode")
        entry["fetch_status"] = entry["fetch_status"] or snap.get("fetchStatus")

    candidates: list[Candidate] = []
    for uid, e in by_uid.items():
        ticker_raw = (e["ticker"] or "").strip()
        if not ticker_raw:
            raise SystemExit(f"Missing ticker for instrumentUid={uid}")
        ticker = normalize_ticker(ticker_raw)
        name = (e["name"] or ticker).strip()
        currency = normalize_currency(e["currency"])
        itype = map_type(e["itype"], e["class_code"], ticker)
        candidates.append(
            Candidate(
                instrument_uid=uid,
                ticker=ticker,
                name=name,
                instrument_type=itype,
                currency=currency,
                figi=e["figi"],
                position_uid=e["position_uid"],
                class_code=e["class_code"],
                fetch_status=e["fetch_status"],
                operation_count=e["ops"],
            )
        )
    return sorted(candidates, key=lambda c: (-c.operation_count, c.ticker, c.instrument_uid))


def http_json(method: str, url: str, body: dict[str, Any] | None = None) -> tuple[int, Any]:
    data = None
    headers = {"Accept": "application/json"}
    if body is not None:
        data = json.dumps(body).encode("utf-8")
        headers["Content-Type"] = "application/json"
    req = urllib.request.Request(url, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=60) as resp:
            raw = resp.read().decode("utf-8")
            payload = json.loads(raw) if raw else None
            return resp.status, payload
    except urllib.error.HTTPError as ex:
        raw = ex.read().decode("utf-8", errors="replace")
        try:
            payload = json.loads(raw) if raw else {"message": str(ex)}
        except json.JSONDecodeError:
            payload = {"message": raw or str(ex)}
        return ex.code, payload


def index_existing_instruments(base_url: str) -> dict[tuple[str, str], dict[str, Any]]:
    status, payload = http_json("GET", f"{base_url.rstrip('/')}/api/instruments")
    if status != 200 or not isinstance(payload, list):
        raise SystemExit(f"GET /api/instruments failed: HTTP {status} {payload}")
    index: dict[tuple[str, str], dict[str, Any]] = {}
    for item in payload:
        index[(str(item["ticker"]), str(item["currency"]).upper())] = item
    return index


def ensure_instrument(
    base_url: str,
    candidate: Candidate,
    existing: dict[tuple[str, str], dict[str, Any]],
) -> tuple[str, str]:
    key = (candidate.ticker, candidate.currency)
    if key in existing:
        return str(existing[key]["id"]), "reuse"

    body = {
        "ticker": candidate.ticker,
        "name": candidate.name[:255],
        "type": candidate.instrument_type,
        "currency": candidate.currency,
        "externalId": None,
    }
    status, payload = http_json("POST", f"{base_url.rstrip('/')}/api/instruments", body)
    if status in (200, 201) and isinstance(payload, dict) and payload.get("id"):
        existing[key] = payload
        return str(payload["id"]), "create"
    if status == 409:
        refreshed = index_existing_instruments(base_url)
        existing.clear()
        existing.update(refreshed)
        if key in existing:
            return str(existing[key]["id"]), "reuse-after-conflict"
    raise SystemExit(
        f"POST /api/instruments failed for {candidate.ticker}/{candidate.currency}: HTTP {status} {payload}"
    )


def link_instrument(
    base_url: str,
    candidate: Candidate,
    instrument_id: str,
    run_id: str | None,
) -> tuple[str, Any]:
    # TICKER_CLASS_CODE uses exchange ticker without '@' suffix.
    link_ticker = candidate.ticker[:-1] if candidate.ticker.endswith("@") else candidate.ticker
    body: dict[str, Any] = {
        "instrumentUid": candidate.instrument_uid,
        "instrumentId": instrument_id,
        "figi": candidate.figi,
        "positionUid": candidate.position_uid,
        "ticker": link_ticker,
        "classCode": candidate.class_code,
        "requestedRunId": run_id,
    }
    status, payload = http_json("POST", f"{base_url.rstrip('/')}/api/t-invest/instrument-links", body)
    if status in (200, 201):
        return "linked", payload
    if status == 409:
        return "conflict", payload
    return f"error:{status}", payload


def print_plan(candidates: list[Candidate], run_id: str | None) -> None:
    print(f"runId: {run_id or '(none in export)'}")
    print(f"candidates (unlinked UIDs): {len(candidates)}")
    print(f"unique ticker+currency: {len({(c.ticker, c.currency) for c in candidates})}")
    print(f"types: {dict(Counter(c.instrument_type for c in candidates))}")
    print(f"currencies: {dict(Counter(c.currency for c in candidates))}")
    print(f"fetchStatus: {dict(Counter(c.fetch_status for c in candidates))}")
    print()
    print(f"{'ops':>4}  {'ticker':14}  {'type':8}  {'ccy':4}  {'class':12}  {'fetch':8}  uid")
    for c in candidates:
        print(
            f"{c.operation_count:4d}  {c.ticker:14}  {c.instrument_type:8}  {c.currency:4}  "
            f"{(c.class_code or '-'):12}  {(c.fetch_status or '-'):8}  {c.instrument_uid}"
        )


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--export", required=True, help="Path to anonymized T-Invest discovery export JSON")
    parser.add_argument("--base-url", default="http://localhost:8080", help="CapitalTracker base URL")
    parser.add_argument("--apply", action="store_true", help="Actually create instruments and links (default: dry-run)")
    parser.add_argument(
        "--all-unlinked",
        action="store_true",
        help="Include all unlinked UIDs from export, not only UNRESOLVED_INSTRUMENT ops",
    )
    parser.add_argument("--run-id", default=None, help="Override requestedRunId for reclassify (default: from export)")
    args = parser.parse_args()

    export_run_id, ops = load_export(args.export)
    run_id = args.run_id or export_run_id
    candidates = collect_candidates(ops, only_unresolved=not args.all_unlinked)
    if not candidates:
        print("Nothing to link.")
        return 0

    print_plan(candidates, run_id)
    print()
    if not args.apply:
        print("Dry-run only. Re-run with --apply to create instruments and links.")
        return 0

    existing = index_existing_instruments(args.base_url)
    created = reused = linked = conflicts = errors = 0
    instrument_ids: dict[tuple[str, str], str] = {}

    for ticker, currency in sorted({(c.ticker, c.currency) for c in candidates}):
        sample = next(c for c in candidates if c.ticker == ticker and c.currency == currency)
        instrument_id, action = ensure_instrument(args.base_url, sample, existing)
        instrument_ids[(ticker, currency)] = instrument_id
        if action == "create":
            created += 1
            print(f"CREATE {ticker}/{currency} -> {instrument_id}")
        else:
            reused += 1
            print(f"REUSE  {ticker}/{currency} -> {instrument_id} ({action})")

    print()
    for c in candidates:
        instrument_id = instrument_ids[(c.ticker, c.currency)]
        action, payload = link_instrument(args.base_url, c, instrument_id, run_id)
        if action == "linked":
            linked += 1
            reclassified = payload.get("reclassifiedOperations") if isinstance(payload, dict) else None
            print(f"LINK   {c.ticker:14} {c.instrument_uid} -> {instrument_id} (reclassified={reclassified})")
        elif action == "conflict":
            conflicts += 1
            print(f"SKIP   {c.ticker:14} {c.instrument_uid} conflict: {payload}")
        else:
            errors += 1
            print(f"ERROR  {c.ticker:14} {c.instrument_uid}: {action} {payload}", file=sys.stderr)

    print()
    print(
        f"Done. created={created} reused={reused} linked={linked} "
        f"conflicts={conflicts} errors={errors}"
    )
    return 1 if errors else 0


if __name__ == "__main__":
    raise SystemExit(main())
