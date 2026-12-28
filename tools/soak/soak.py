"""Read-only Android soak sampler for TouchCat. No device lifecycle actions."""
from __future__ import annotations

import argparse
from dataclasses import dataclass
from datetime import datetime, timezone
from functools import partial
import json
import math
import os
from pathlib import Path
import re
import statistics
import subprocess
import sys
import time
from typing import Callable, Iterable, Mapping, Sequence

APP = "io.github.wboat.touchcat"
PROCESS = "io.github.wboat.touchcat"
SERVICE_CLASSES = (
    "io.github.wboat.touchcat.overlay.CatService",
    "io.github.wboat.touchcat.overlay.ScrollFollowService",
)
QUERIES = ("process", "pss", "thermal", "power", "services", "windows")
PRESET_HOURS = (8, 24, 72)


def record_path(out: Path) -> Path:
    return out / "samples.jsonl"


def summary_path(out: Path) -> Path:
    return out / "summary.json"


def utc(timestamp: float) -> str:
    return datetime.fromtimestamp(timestamp, timezone.utc).isoformat(timespec="milliseconds")


def parse_duration(value: str) -> float:
    """Hours for '8', '24h', '1.5h', or milliseconds for 'ms:1500'."""
    text = value.strip().lower()
    if text.startswith("ms:"):
        try:
            hours = float(text[3:]) / 3600000
        except ValueError as exc:
            raise ValueError(f"invalid duration {text!r}") from exc
    else:
        try:
            hours = float(text.removesuffix("h"))
        except ValueError as exc:
            raise ValueError(f"invalid duration {text!r}") from exc
    if not math.isfinite(hours) or hours <= 0:
        raise ValueError("duration must be finite and positive")
    return hours


def parse_interval(value: str) -> float:
    try:
        seconds = float(value.strip().lower().removesuffix("s"))
    except ValueError as exc:
        raise ValueError(f"invalid interval {value!r}") from exc
    if not math.isfinite(seconds) or seconds <= 0:
        raise ValueError("interval must be finite and positive")
    return seconds


def parse_pss(text: str, pid: int | None = None) -> list[dict[str, object]] | None:
    """Return one queried PID's PSS breakdown in MiB; never system totals.

    Supports AOSP App Summary (plain KiB table columns or labeled KiB rows)
    and the earlier Pss/Private table. Missing/ambiguous input is unknown.
    """
    pids = re.findall(r"(?im)^\*\* MEMINFO in pid ([0-9]+) \[|^[ \t]*PID:[ \t]*([0-9]+)", text)
    pids = [a or b for a, b in pids]
    if pid is not None and any(int(n) != pid for n in pids):
        raise ValueError("meminfo belongs to a different PID")
    headings = list(re.finditer(r"(?mi)^[ \t]*(?:App Summary|\*{0,2}[ \t]*APP SUMMARY[^\n]*)$", text))
    if len(headings) > 1:
        raise ValueError("multiple App Summary sections; ambiguous process")
    if headings:
        tail = text[headings[0].end():]
        rows: list[dict[str, object]] = []
        reported: int | None = None
        for line in tail.splitlines():
            if not line.strip():
                continue
            if re.match(r"^[ \t]*(?:PSS by process|Total PSS by process|Total RAM|Total RSS by)", line, re.I):
                break
            stop = re.match(r"^[ \t]*(TOTAL PSS:|TOTAL RSS:|$)", line, re.I)
            if stop:
                total = re.match(r"^[ \t]*TOTAL PSS:[ \t]*([0-9]+)", line, re.I)
                if total:
                    reported = int(total[1])
                break
            row = re.match(r"^[ \t]*([A-Za-z][A-Za-z ]+?):[ \t]+([0-9]+)(?:[ \t]+[0-9]+)*[ \t]*$", line)
            if row and row[1].strip() in ("Java Heap", "Native Heap", "Code", "Stack", "Graphics", "Private Other", "System", "Unknown"):
                # First number is PSS KiB (header says Pss(KB)); Rss etc are ignored.
                rows.append({"label": row[1].strip(), "kib": int(row[2]), "mib": round(int(row[2]) / 1024, 3)})
        if not rows:
            raise ValueError("App Summary contains no numeric PSS rows")
        if reported is not None and abs(sum(int(row["kib"]) for row in rows) - reported) > 16 * len(rows):
            raise ValueError("App Summary PSS row sum disagrees with TOTAL PSS")
        return rows
    head = re.search(r"(?mi)^\*\* MEMINFO in pid [0-9]+ \[.*\] \*\*$", text)
    if not head or text.find("Pss", head.end(), head.end() + 600) < 0:
        return None
    # Earlier format: table values are KiB; first numeric column is Pss Total.
    rows: list[dict[str, object]] = []
    in_table = False
    for line in text[head.end():].splitlines():
        if re.match(r"^ {2,}\S", line) and not line.lstrip().startswith("*"):
            parts = line.split()
            if parts and parts[0] in ("TOTAL", "Native", "Dalvik", "Code", "Stack", "Graphics", "Private", "System", "Unknown", "GL", "WebView", "ViewRootImpl"):
                # Stop after last memory rows, before totals/system sections.
                if parts[0] == "TOTAL":
                    break
                nums = [int(v) for v in parts if re.fullmatch(r"-?\d+", v)]
                if len(nums) >= 3:
                    label = " ".join(parts[:next((i for i, x in enumerate(parts) if re.fullmatch(r"-?\d+", x)), len(parts))])
                    rows.append({"label": label, "kib": nums[0], "mib": round(nums[0] / 1024, 3)})
                    in_table = True
        elif in_table and line.strip():
            break
    return rows or None


@dataclass(frozen=True)
class Query:
    name: str
    args: tuple[str, ...]


def build_queries() -> tuple[Query, ...]:
    # Exclusive query whitelist. No logcat, dump, file I/O, screenshots, input,
    # install, force-stop, settings, shell metacharacters or lifecycle actions.
    return (
        Query("process", ("shell", "pidof", PROCESS)),
        Query("pss", ("shell", "dumpsys", "meminfo", PROCESS)),
        Query("thermal", ("shell", "dumpsys", "thermalservice")),
        Query("power", ("shell", "dumpsys", "battery")),
        Query("services", ("shell", "dumpsys", "activity", "services", PROCESS, "-a")),
        Query("windows", ("shell", "dumpsys", "window", "windows")),
    )


def parse_windows(text: str, app: str) -> dict[str, object]:
    # Retain only TouchCat window *titles*, not other applications' UI.
    entries: list[str] = []
    names: list[str] = []
    if not re.search(r"(?m)^\s*WINDOW MANAGER WINDOWS", text):
        raise ValueError("missing WINDOW MANAGER WINDOWS section")
    # Android 15 puts the colon after Window{...}, older dumps after the number.
    for block in re.split(r"(?m)(?=^[ \t]*Window #\d+:?[ \t])", text)[1:]:
        # Unresolvable window headers are never attributed to our app.
        if not re.search(rf"(?m)^[ \t]*mOwnerUid=\d+[^\n]*[ \t]package={re.escape(app)}(?=\s|$)", block):
            continue
        header = re.search(r"(?m)^[ \t]*Window #\d+:?[ \t]+Window\{([^}\n]+)\}:?[ \t]*$", block)
        if not header:
            continue
        parts = header[1].split(maxsplit=2)
        label = parts[2] if len(parts) == 3 else ""
        if label and re.fullmatch(r"[A-Za-z][A-Za-z0-9_. -]{0,96}", label):
            names.append(label)
            entries.append(label)
    return {"count": len(entries), "names": sorted(set(names)), "titles": entries}


def _services_section(text: str, process: str) -> str | None:
    # Offset the returned section relative to the input so the service dump's
    # details can be read in place without copying arbitrary diagnostic text.
    match = re.search(r"(?mi)^\s*(?:ACTIVITY|SERVICE) MANAGER SERVICES", text)
    if not match:
        return None
    return text[match.start():]


def parse_services(text: str, process: str, classes: Sequence[str] = SERVICE_CLASSES) -> dict[str, object]:
    section = _services_section(text, process)
    if section is None:
        return {"count": 0, "records": []}
    records = []
    # Current ServiceDumper emits "  * ServiceRecord{<hex> u0 <pkg>/.Service}".
    # Earlier textual dumps have the same record header with other indentation.
    marker = re.compile(r"(?m)^[ \t]*(?:\*[ \t]*)?(ServiceRecord\{[^\n]+\})")
    headers = list(marker.finditer(section))
    for index, match in enumerate(headers):
        first_line = match[1]
        owner = first_line.removeprefix("ServiceRecord{").split("}", 1)[0]
        # Modern ServiceRecord dumps append c:<caller> after the component.
        component = next((part for part in owner.split() if '/' in part), '')
        app, sep, service = component.partition("/")
        if not sep or app != process:
            continue
        wanted = [(c if not c.startswith(process + ".") else c[len(process) + 1:])
                  for c in classes]
        service = service if service.startswith(".") or service.startswith(process + ".") else "." + service
        short = service.removeprefix(process).lstrip(".")
        parts = [c for c, w in zip(classes, wanted) if w.removeprefix(process).lstrip(".") == short]
        if not parts:
            continue
        record: dict[str, object] = {"classes": sorted(set(parts)), "foreground": None, "uid": None}
        uid = re.search(r"\b[Aa]=\d+\s+(\d+)", first_line)
        if uid:
            record["uid"] = int(uid[1])
        # Bound details start in the same record. Read only isForeground/app=;
        # other services' and arbitrary notification/intent payloads are ignored.
        start = match.end()
        end = headers[index + 1].start() if index + 1 < len(headers) else len(section)
        body = section[start:end]
        if re.search(r"(?m)^[ \t]+app=", body):
            record["app_attached"] = bool(re.search(r"(?m)^[ \t]+app=ProcessRecord\{", body))
        state = re.search(r"(?m)^[ \t]+isForeground=(true|false)\b", body)
        if state:
            record["foreground"] = state[1] == "true"
        records.append(record)
    return {"count": len(records), "records": records}


def parse_power(text: str) -> dict[str, object]:
    match = re.search(r"(?mi)^\s*Current Battery Service state:\s*\n?(.*)$", text)
    if not match:
        raise ValueError("missing Current Battery Service state")
    # Stop at emulator-capacity or next top-level service section; do not keep
    # unrelated telemetry or infer health.
    floats: dict[str, float] = {}
    for line in text[match.start():].splitlines()[1:]:
        if re.match(r"^\s*(?:Emulator|MITemp|Battery LLT|[-=]{3,})\b", line):
            break
        item = re.match(r"^\s*(level|scale|voltage|temperature|current(?:_now)?|charge_counter):\s*(-?\d+)\s*$", line, re.I)
        if item:
            key = item[1].lower()
            floats[key] = int(item[2])
    if "level" not in floats or "scale" not in floats or not 1 <= floats["scale"] <= 10000 or not 0 <= floats["level"] <= floats["scale"]:
        raise ValueError("missing or invalid battery level/scale")
    scale = int(floats.pop("scale"))
    level = (int(floats.pop("level")) * 100 + scale // 2) // scale

    if "temperature" in floats and abs(floats["temperature"]) > 2000:
        raise ValueError("invalid battery temperature")
    return {"level_pct": level, "raw": floats}


def parse_thermal(text: str) -> list[dict[str, object]]:
    """Keep original ThermalService sensor names and raw values, no fabricated °C."""
    if not re.search(r"(?mi)^\s*(?:IsStatusOverride:|Thermal Status:|HAL Ready:|Current temperatures(?: from HAL)?:)", text):
        raise ValueError("missing ThermalService output")
    if not re.search(r"(?mi)^\s*HAL Ready:\s*true\s*$", text):
        return []
    tail = text.split("Current temperatures from HAL:", 1)
    if len(tail) != 2:
        tail = text.split("Current temperatures", 1)
    if len(tail) != 2:
        return []
    tail = tail[1].lstrip(" :\r\n")
    lines = tail.splitlines()
    # Native thermal HAL structs are printed in a readable multiline format.
    if "Temperature{" in tail or "mValue=" in tail:
        stops = re.finditer(r"(?m)^[ \t]*(?:Current cooling devices|Temperature static thresholds|Temperature headroom)", tail)
        stop = next((i.start() for i in stops if i.start() > 0), len(tail))
        tail = tail[:stop]
        values: list[dict[str, object]] = []
        for sound in re.finditer(r"Temperature\{([^}]*)\}", tail, re.S):
            row = dict(re.findall(r"\b(mValue|mName|mType|mStatus)=([^,\n}]+)", sound[1]))
            if "mValue" in row and "mName" in row and re.fullmatch(r"-?[0-9]+(?:\.[0-9]+)?", row["mValue"].strip()):
                values.append({"sensor": row["mName"], "raw": float(row["mValue"]), "type": row.get("mType")})
        if values:
            return values
    values: list[dict[str, object]] = []
    pattern = re.compile(r"^\s*([^\s:][^:]{0,79}?)\s*:\s*(-?\d+(?:\.\d+)?)\s*(?:$|\(|,|\s+(?:C|mC|°C))")

    def flush(pending: str | None, replies: list[float], extra: list[str]) -> None:
        if pending is None:
            return
        if len(replies) != len(extra) + 1:
            raise ValueError(f"ambiguous sensor columns for {pending}")
        for sensor, raw in zip([pending, *extra], replies):
            values.append({"sensor": sensor.strip(), "raw": raw})

    current: str | None = None
    replies: list[float] = []
    extra: list[str] = []
    for line in lines:
        if not line.strip() or re.match(r"^\s*(?:[-=]{3,}|MITemp|Battery LLT)", line):
            break
        if ":" in line and not re.match(r"^\s{8,}", line):
            # AOSP standard sensor table uses thermalservice dumps with labelled rows.
            # Variant "cpu0: 41.5 cpu1: 42.0" keeps columns on one line.
            label = line.split(":", 1)[0].strip()
            words = [m for m in re.finditer(r"([A-Za-z][A-Za-z0-9_ .-]{0,60}?)\s*:\s*(-?\d+(?:\.\d+)?)(?=\s|$|;)", line)]
            if len(words) > 1:
                flush(current, replies, extra)
                current, replies, extra = None, [], []
                for item in words:
                    values.append({"sensor": item[1].strip(), "raw": float(item[2])})
                continue
            direct = pattern.fullmatch(line)
            if direct and len(line) - len(line.lstrip()) <= 4:
                flush(current, replies, extra)
                current, replies, extra = None, [], []
                values.append({"sensor": direct[1].strip(), "raw": float(direct[2])})
                continue
            # Section headings (Type / Name / Temp) are not sensor rows.
            if re.match(r"^\s{0,5}[A-Z][A-Za-z ]+:\s*$", line):
                flush(current, replies, extra)
                current, replies, extra = None, [], []
                continue
        if current is not None:
            numeric = re.findall(r"(?<!\w)-?\d+(?:\.\d+)?(?=\s*(?:,|$|\(|C\b|mC\b))", line)
            if numeric:
                replies.extend(float(value) for value in numeric)
                extras = re.findall(r"\b([A-Za-z][A-Za-z0-9_.+-]{0,45}?)\s*=\s*-?\d+(?:\.\d+)?", line)
                extra.extend(extras)
    flush(current, replies, extra)
    return values


def parse_process(text: str, process: str) -> int | None:
    """pidof without -s may return PID/package lines for several processes."""
    lines = [line.strip() for line in text.splitlines() if line.strip()]
    pids: list[int] = []
    for line in lines:
        match = re.fullmatch(r"(\d+)(?:\s+(\S+))?", line)
        if not match:
            raise ValueError("unexpected pidof reply")
        if match[2] is not None and match[2].isdigit():
            raise ValueError("more than one PID for the application process")
        if match[2] is not None and match[2] != process:
            continue
        if match[2] is None and len(lines) == 1 and len(line.split()) == 2:
            # Output from `pidof NAME` when all tokens are PID digits.
            pids.extend(int(n) for n in line.split())
        else:
            pids.append(int(match[1]))
    if len(pids) > 1:
        raise ValueError("more than one PID for the application process")
    return pids[0] if pids else None


def parse_sample(replies: Mapping[str, str], *, started: float, finished: float, app: str = APP,
                 process: str = PROCESS, service_classes: Sequence[str] = SERVICE_CLASSES,
                 prev_pid: int | None = None) -> dict[str, object]:
    """Build even a negative/partial observation; failures never equal absence."""
    elapsed = round(finished - started, 3)
    record: dict[str, object] = {
        "schema": 1, "at_utc": utc(started), "elapsed_s": elapsed, "duration_s": elapsed,
        "app": app, "process": process, "service_classes": list(service_classes),
        "pid": None, "pss_mib": None, "pss_rows": [], "temperature": [],
        "battery_level_pct": None, "battery_raw": None, "process_change": "unobserved",
        "service_count": None, "services": None, "window_count": None, "windows": [],
        "health": "unobserved", "query_errors": [],
    }

    def query(name: str) -> str | None:
        value = replies.get(name)
        if value is None:
            record["query_errors"].append({"query": name, "error": "no reply"})
            return None
        if value.startswith("soak-error:"):
            record["query_errors"].append({"query": name, "error": value.removeprefix("soak-error:").strip() or "failed"})
            return None
        return value

    pid_reply = query("process")
    if pid_reply is not None:
        try:
            pid = parse_process(pid_reply, process)
            record["pid"] = pid
            if prev_pid is not None and pid is not None:
                # Android can reuse a PID (e.g. after reboot). Same ID is not proof
                # that no recreation happened; only a different ID is a positive.
                record["process_change"] = "replaced" if prev_pid != pid else "reused"
                if prev_pid != pid:
                    record["pid_previous"] = prev_pid
        except ValueError as exc:
            record["query_errors"].append({"query": "process", "error": str(exc)})
    if record["pid"] is not None:
        pss_reply = query("pss")
        if pss_reply is not None:
            try:
                rows = parse_pss(pss_reply, record["pid"])
            except ValueError as exc:
                record["query_errors"].append({"query": "pss", "error": str(exc)})
                rows = None
            if rows is not None:
                record["pss_rows"] = rows
                total = next((r for r in rows if str(r["label"]).casefold() == "total pss"), None)
                if total is None and isinstance(record["pid"], int) and len(rows) == 1:
                    only = rows[0]
                    exact = re.fullmatch(
                        rf"{re.escape(process)}\s*\(pid\s+{record['pid']}\)(?:\s+\(user\s+\d+\))?",
                        str(only["label"]), re.IGNORECASE,
                    )
                    # Legacy summary tables have one process row, not Java/Native bins.
                    if exact:
                        record["pss_mib"] = only["mib"]
                if total is not None:
                    record["pss_mib"] = total["mib"]
                else:
                    record["total_pss_mib"] = round(sum(float(r["mib"]) for r in rows), 3)
                    record["pss_mib"] = record["total_pss_mib"]
                sized = [r for r in rows if "own_kib" in r and "shared_kib" in r]
                if sized:
                    # App Summary's Total PSS includes Java PSS; Native+Java can
                    # instead be preferred when Total PSS is absent in older dumps.
                    reported = record.get("pss_mib", record.get("total_pss_mib"))
                    csum = sum(int(r["own_kib"]) + int(r["shared_kib"]) for r in sized) / 1024
                    if isinstance(reported, (int, float)) and abs(csum - reported) > max(0.05, 0.002 * len(sized)):
                        record["query_errors"].append({"query": "pss", "error": "PSS row sum differs from reported total"})
            elif rows is None:
                record["query_errors"].append({"query": "pss", "error": "missing App Summary"})
    # No PID means there is no process-scoped PSS to query; other evidence
    # decides alive/absent/partial. Do not fabricate a PSS failure or zero.

    def parse_query(name: str, function: Callable[[str], object]) -> None:
        reply = query(name)
        if reply is not None:
            try:
                function(reply)
            except ValueError as exc:
                record["query_errors"].append({"query": name, "error": str(exc)})

    def read_power(reply: str) -> None:
        power = parse_power(reply)
        record["battery_level_pct"] = power["level_pct"]
        record["battery_raw"] = power["raw"]

    def read_services(reply: str) -> None:
        result = parse_services(reply, process, service_classes)
        record["service_count"] = result["count"]
        record["services"] = result["records"]

    def read_windows(reply: str) -> None:
        result = parse_windows(reply, app)
        record["window_count"] = result["count"]
        record["windows"] = result["titles"]

    parse_query("thermal", lambda r: record.update(temperature=parse_thermal(r)))
    parse_query("power", read_power)
    parse_query("services", read_services)
    parse_query("windows", read_windows)
    failed = {error["query"] for error in record["query_errors"]}
    if not failed and record["pid"] is not None and (record["pss_mib"] is not None or record.get("total_pss_mib") is not None):
        record["health"] = "alive"
    elif not failed and record["pid"] is None and record["service_count"] == 0 and not record["windows"]:
        record["health"] = "absent"
    elif record["pid"] is not None or record["pss_rows"] or record["services"] or record["windows"]:
        record["health"] = "partial"
    return record


class AdbReadOnly:
    """Sequential fixed-argv adb queries with an outer per-sample timeout."""

    def __init__(self, adb: str = "adb", serial: str | None = None,
                 sample_timeout: float = 15, runner: Callable[..., subprocess.CompletedProcess[str]] | None = None,
                 clock: Callable[[], float] = time.monotonic, wall: Callable[[], float] = time.time):
        if not adb or not math.isfinite(sample_timeout) or sample_timeout <= 0:
            raise ValueError("adb must be nonempty and timeout positive")
        self.adb, self.serial, self.sample_timeout = adb, serial, sample_timeout
        self.runner = runner or subprocess.run
        self.clock, self.wall = clock, wall

    def _run(self, args: Sequence[str], timeout: float) -> str:
        if not math.isfinite(timeout) or timeout <= 0:
            return "soak-error:query timeout"
        argv = [self.adb, *(["-s", self.serial] if self.serial else []), *args]
        if tuple(args[:1]) not in (("devices",), ("shell",)):
            raise ValueError("unsupported adb operation")
        try:
            proc = self.runner(argv, capture_output=True, text=True, encoding="utf-8", errors="replace",
                               timeout=timeout, check=False)
        except subprocess.TimeoutExpired:
            return "soak-error:query timeout"
        except OSError as exc:
            return f"soak-error:adb unavailable ({type(exc).__name__})"
        if proc.returncode:
            error_text = proc.stderr or ""
            # Wrapper/test doubles may put adb's transport diagnostic on stdout.
            lowered = (error_text or proc.stdout or "").lower()
            if "unauthorized" in lowered:
                return "soak-error:unauthorized; authorize USB debugging and rerun"
            if "no devices" in lowered or "no device" in lowered:
                return "soak-error:no device or emulator connected"
            if any(part in lowered for part in ("device offline", "not found", "cannot connect", "not connected", "device not found", "closed")):
                return "soak-error:connection lost or device offline"
            # Do not persist arbitrary OEM output; only a fixed short diagnostic.
            return f"soak-error:adb exited {proc.returncode}"
        return proc.stdout

    def devices(self, timeout: float | None = None) -> tuple[str, str | None]:
        result = self._run(("devices",), self.sample_timeout if timeout is None else timeout)
        if result.startswith("soak-error:"):
            return "error", result.removeprefix("soak-error:")
        states: list[str] = []
        for line in result.splitlines():
            match = re.match(r"^([^\s]+)\t(\S+)", line)
            if match:
                if "devices" in line.lower():
                    return "error", "unexpected adb devices header"
                states.append(f"{match[2]}:{match[1]}")
        if not states:
            if "List of devices" in result:
                return "no-device", "no device or emulator connected"
            return "error", "unreadable adb device list"
        if any(state.startswith("unauthorized:") for state in states):
            return "error", "one or more adb devices are unauthorized"
        online = [state for state in states if state.startswith("device:")]
        if self.serial:
            if f"device:{self.serial}" not in online:
                return "no-device", "requested serial not available online"
            return "device", self.serial
        if len(online) != 1:
            return "no-device", "select one online device with --serial" if online else "no authorized online device"
        return "device", online[0].removeprefix("device:")

    def sample(self, *, prev_pid: int | None = None, timeout: float | None = None) -> tuple[dict[str, object], float]:
        started = self.wall()
        timeout = self.sample_timeout if timeout is None else timeout
        if not math.isfinite(timeout) or timeout <= 0:
            raise ValueError("sample timeout must be positive and finite")
        deadline = self.clock() + timeout
        status, serial = self.devices(timeout=timeout)
        replies: dict[str, str] = {}
        if status != "device":
            replies = {q.name: "soak-error:" + (serial or "no device") for q in build_queries()}
        else:
            saved = self.serial
            self.serial = serial
            try:
                for q in build_queries():
                    remaining = deadline - self.clock()
                    replies[q.name] = "soak-error:query timeout" if remaining <= 0 else self._run(q.args, remaining)
                    if replies[q.name].startswith("soak-error:"):
                        # Abort remaining queries on transport loss/unauthorized;
                        # don't waste time trying to reach a gone device.
                        if not any(part in replies[q.name] for part in ("query timeout",)):
                            for rest in build_queries():
                                replies.setdefault(rest.name, replies[q.name])
                            break
            finally:
                self.serial = saved
        return parse_sample(replies, started=started, finished=self.wall(), prev_pid=prev_pid), started


def collect(adb: AdbReadOnly, *, hours: float, interval_s: float, out: Path,
            sample_timeout: float = 30, max_runs: int | None = None,
            monotonic: Callable[[], float] = time.monotonic, sleeper: Callable[[float], None] = time.sleep,
            progress: Callable[[str], None] | None = None) -> dict[str, object]:
    """Foreground collection for a test runner, never a daemon or an OS schedule."""
    if not math.isfinite(hours) or hours <= 0 or not math.isfinite(interval_s) or interval_s <= 0:
        raise ValueError("hours and interval must be finite and positive")
    if not math.isfinite(sample_timeout) or sample_timeout <= 0:
        raise ValueError("sample_timeout must be finite and positive")
    if max_runs is not None and max_runs <= 0:
        raise ValueError("max_runs must be positive; presets have no cap")
    out.mkdir(parents=True, exist_ok=True)
    path = record_path(out)
    manifest = out / "run.json"
    if path.exists() or manifest.exists():
        raise FileExistsError("run output already exists; use a fresh --out directory")
    total_s = hours * 3600
    started = monotonic()
    deadline = started + total_s
    next_at = started
    runs = 0
    prev_pid: int | None = None
    with path.open("x", encoding="utf-8", newline="\n") as handle, manifest.open("x", encoding="utf-8") as meta_file:
        meta = {"schema": 1, "kind": "soak-run", "state": "interrupted", "requested_hours": hours,
                "interval_s": interval_s, "sample_timeout_s": sample_timeout, "samples": path.name}
        def checkpoint() -> None:
            meta_file.seek(0)
            meta_file.write(json.dumps(meta, ensure_ascii=False, indent=2) + "\n")
            meta_file.truncate()

        checkpoint()
        try:
            while next_at <= deadline:
                if max_runs is not None and runs >= max_runs:
                    meta["state"] = "sample-limit"
                    break
                ahead = next_at - monotonic()
                if ahead > 0:
                    sleeper(ahead)
                record, _ = adb.sample(prev_pid=prev_pid, timeout=sample_timeout)
                # Wall elapsed can jump when the device clock changes. Keep both;
                # the nominal-coverage denominator uses calibrated host monotonic.
                ended = monotonic()
                record["elapsed_s"] = round(max(0.0, min(total_s, ended - started)), 3)
                record["duration_s"] = record["elapsed_s"]
                record["host_monotonic_s"] = ended
                pid = record["pid"]
                if isinstance(pid, int):
                    prev_pid = pid
                handle.write(json.dumps(record, ensure_ascii=False, allow_nan=False) + "\n")
                handle.flush()
                runs += 1
                if progress:
                    progress(f"soak: sample={runs} elapsed_s={record['elapsed_s']} health={record['health']}")
                next_at += interval_s
            else:
                meta["state"] = "complete"
        finally:
            meta.update(observed_span_s=round(max(0.0, min(total_s, monotonic() - started)), 3))
            checkpoint()
    return summarize(out)


def load_records(path: Path) -> list[dict[str, object]]:
    records: list[dict[str, object]] = []
    if not path.exists():
        return records
    for number, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
        if not line.strip():
            continue
        try:
            row = json.loads(line)
        except json.JSONDecodeError as exc:
            raise ValueError(f"invalid JSON at line {number}") from exc
        if not isinstance(row, dict) or row.get("schema") != 1:
            raise ValueError(f"unsupported record schema at line {number}")
        for key in ("elapsed_s", "host_monotonic_s"):
            value = row.get(key)
            if not isinstance(value, (int, float)) or not math.isfinite(value):
                raise ValueError(f"invalid {key} at line {number}")
        records.append(row)
    return records


def summarize(out: Path, *, expected_hours: float | None = None) -> dict[str, object]:
    """Recompute JSON-only stats offline; absent data is None, never zero."""
    meta: dict[str, object] = {}
    if (out / "run.json").is_file():
        meta = json.loads((out / "run.json").read_text(encoding="utf-8"))
    if not isinstance(meta, dict) or meta.get("schema") not in (None, 1):
        raise ValueError("unsupported run manifest")
    if expected_hours is None:
        expected_hours = meta.get("requested_hours")
    if expected_hours is not None and (not isinstance(expected_hours, (int, float)) or not math.isfinite(expected_hours) or expected_hours <= 0):
        raise ValueError("expected_hours must be finite and positive")
    records = load_records(record_path(out))

    def stats(values: Iterable[float]) -> dict[str, object]:
        data = [float(value) for value in values]
        if not data:
            return {"n": 0, "mean": None, "min": None, "max": None, "median": None}
        return {"n": len(data), "mean": round(sum(data) / len(data), 3), "min": round(min(data), 3),
                "max": round(max(data), 3), "median": round(statistics.median(data), 3)}

    span = max((float(record["elapsed_s"]) for record in records), default=None)
    result: dict[str, object] = {
        "schema": 1, "kind": "soak-summary", "samples": len(records),
        "requested_hours": expected_hours, "observed_span_s": span,
        "run_state": meta.get("state", "completed-records-only"),
        "states": {s: sum(r.get("health") == s for r in records) for s in ("alive", "absent", "partial", "unobserved")},
        "query_failures": {q: sum(any(e.get("query") == q for e in r.get("query_errors", [])) for r in records) for q in QUERIES},
        "pss": {"total_mib": stats(r["pss_mib"] for r in records if isinstance(r.get("pss_mib"), (int, float))),
                "component_sum_mib": stats(r["total_pss_mib"] for r in records if isinstance(r.get("total_pss_mib"), (int, float))),
                "per_row_mib": {}},
        "battery_level_pct": stats(r["battery_level_pct"] for r in records if isinstance(r.get("battery_level_pct"), (int, float))),
        "process": {"observed_present": sum(isinstance(r.get("pid"), int) for r in records),
                    "pid_changes": sum(r.get("process_change") == "replaced" for r in records),
                    "same_pid_observations": sum(r.get("process_change") == "reused" for r in records),
                    "pid_reuse_note": "same PID alone does not prove restart absence"},
        "services": {"observed_present": sum(bool(r.get("service_count")) for r in records if isinstance(r.get("service_count"), int)),
                     "verified_absent": sum(
                         r.get("services") == [] and not any(e.get("query") == "services" for e in r.get("query_errors", []))
                         for r in records),
                     "by_class_observed_present": {c: sum(c in [cls for s in (r.get("services") or []) for cls in s.get("classes", [])] for r in records) for c in SERVICE_CLASSES}},
        "windows": {"observed_present": sum(r.get("window_count", 0) > 0 for r in records if isinstance(r.get("window_count"), int)),
                    "by_title_observed_present": {t: sum(t in (r.get("windows") or []) for r in records) for t in ("TouchCat", "TouchCat toy", "TouchCat diagnostics")}},
    }
    rows: dict[str, list[float]] = {}
    thermal: dict[str, list[float]] = {}
    for record in records:
        for row in record.get("pss_rows", []):
            if isinstance(row.get("label"), str) and isinstance(row.get("mib"), (int, float)):
                rows.setdefault(row["label"], []).append(row["mib"])
        for item in record.get("temperature", []):
            if isinstance(item.get("sensor"), str) and isinstance(item.get("raw"), (int, float)):
                thermal.setdefault(item["sensor"], []).append(item["raw"])
    result["pss"]["per_row_mib"] = {label: stats(values) for label, values in sorted(rows.items())}
    result["temperature"] = [{"sensor": sensor, "unit": "reported-raw", **stats(values)}
                             for sensor, values in sorted(thermal.items())]
    if expected_hours is None:
        result["duration_state"] = "unspecified"
    else:
        result["duration_state"] = "nominal" if span is not None and span >= expected_hours * 3600 else "incomplete"
    caveats: list[str] = []
    if result["states"]["unobserved"] or result["states"]["partial"]:
        caveats.append("query failures/partial data: no negative inference about the app")
    if result["process"]["pid_changes"]:
        caveats.append("only inter-sample process changes observed; same-PID reuse possible")
    if result["duration_state"] != "nominal":
        caveats.append("fewer observation hours than requested; missing data is not zero")
    if result["run_state"] == "interrupted":
        caveats.append("run interrupted; sample files may omit the last in-flight sample")
    if records and (span == 0 or len(records) < 2):
        caveats.append("single/zero-span capture gives no long-run stability evidence")
    caveats.append("observations only: screen off, activity removal or window hiding is not proof of service start/stop")
    caveats.append("nominal window end/sampling gaps do not guarantee continuous runtime")
    if any(e.get("query") == "pss" and "differs" in e.get("error", "") for r in records for e in r.get("query_errors", [])):
        caveats.append("check PSS row labels/totals; units and dump conventions can differ by Android version")
    result["caveats"] = caveats
    summary_path(out).write_text(json.dumps(result, ensure_ascii=False, indent=2, allow_nan=False) + "\n", encoding="utf-8")
    return result


def main(argv: Sequence[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__, allow_abbrev=False)
    sub = parser.add_subparsers(dest="command", required=True)
    run = sub.add_parser("run", help="foreground-only; returns after chosen finite duration")
    hours = run.add_mutually_exclusive_group()
    hours.add_argument("--hours", default=None, help="positive hours, e.g. 8h, 24h, 72h, 0.25, ms:1500")
    hours.add_argument("--preset", choices=PRESET_HOURS, type=int, help="8, 24 or 72 hours")
    run.add_argument("--interval", default="1800", help="seconds between scheduled samples (default 1800)")
    run.add_argument("--out", required=True, type=Path, help="new directory for health records")
    run.add_argument("--adb", default="adb")
    run.add_argument("--serial")
    run.add_argument("--sample-timeout", default=30, type=float, help="cumulative seconds allowed per probe")
    run.add_argument("--max-samples", default=None, type=int, help="optional finite cap; marked sample-limit")
    stats = sub.add_parser("summarize", help="offline statistics from an existing run directory")
    stats.add_argument("--out", required=True, type=Path)
    stats.add_argument("--hours", default=None, help="expected hours; defaults to run.json")
    args = parser.parse_args(argv)
    try:
        if args.command == "run":
            selected_hours = float(args.preset) if args.preset else parse_duration(args.hours or "8")
            adb = AdbReadOnly(adb=args.adb, serial=args.serial, sample_timeout=args.sample_timeout)
            result = collect(adb, hours=selected_hours, interval_s=parse_interval(args.interval),
                             out=args.out, sample_timeout=args.sample_timeout, max_runs=args.max_samples,
                             progress=lambda text: print(text, file=sys.stderr, flush=True))
        else:
            result = summarize(args.out, expected_hours=parse_duration(args.hours) if args.hours is not None else None)
    except (OSError, ValueError, KeyError, TypeError) as exc:
        print(f"soak: {exc}", file=sys.stderr)
        return 2
    print(json.dumps(result, ensure_ascii=False, allow_nan=False))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
