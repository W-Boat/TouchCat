"""Offline contract tests. Every Android payload here is hand-written test data."""
from __future__ import annotations

import copy
import json
from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest.mock import patch

from tools.soak import (
    AdbReadOnly, PROCESS, QUERIES, build_queries, collect, load_records, parse_power, parse_process,
    parse_pss, parse_services, parse_thermal, parse_windows, record_path, summarize, summary_path,
)
from tools.soak.soak import main, parse_duration, parse_interval, parse_sample


def fixtures(pid=4100, pss_kib=34000):
    data = pss_kib * 1024
    own = data // 2
    suffix = f"                Native Heap:    {pss_kib // 2}K\n                Dalvik Heap:    {pss_kib // 2}K\n"
    app = f"               app=ProcessRecord{{70ab12a {pid}:io.github.wboat.touchcat/u0a190}}\n"
    summary = f"""
** MEMINFO in pid {pid} [io.github.wboat.touchcat] **
APP SUMMARY
                       Pss(KB)                        Rss(KB)
                        ------                         ------
           Java Heap:     {pss_kib // 2}                           {pss_kib // 2 * 1024}
         Native Heap:     {pss_kib - pss_kib // 2}                           {(pss_kib - pss_kib // 2) * 1024}

               TOTAL PSS:    {pss_kib}            TOTAL RSS:    {pss_kib * 1024}       TOTAL SWAP PSS: 0

PSS by process:
      {pss_kib}K: io.github.wboat.touchcat (pid {pid})
      100000K: com.example.other (pid 2000)
"""
    return {
        "process": f"{pid} io.github.wboat.touchcat\n",
        "pss": summary + suffix * 3,
        "thermal": """IsStatusOverride: false
Thermal Status: 0
HAL Ready: true
Current temperatures from HAL:
    Temperature{mValue=42.5, mType=CPU, mName=cpu-0-0-0, mStatus=0}
    Temperature{mValue=38100.0, mType=BATTERY, mName=battery, mStatus=0}
Current cooling devices from HAL:
    CoolingDevice{mValue=0, mType=0, mName=cooler}
""",
        "power": """Current Battery Service state:
  AC powered: true
  USB powered: false
  status: 2
  level: 71
  scale: 100
  voltage: 4412
  temperature: 321
  technology: Li-ion
""",
        "services": "\n".join([
            "ACTIVITY MANAGER SERVICES (dumpsys activity services)", "  * ServiceRecord{70a112b u0 io.github.wboat.touchcat/.overlay.CatService}",
            f"    app=ProcessRecord{{70ab12a {pid}:io.github.wboat.touchcat/u0a190}}", "    created=+10s42ms started=true connections=0",
            "    isForeground=true foregroundId=1 types=0x40000000 foregroundNoti=Notification(private data)",
            "  * ServiceRecord{70a223c u0 io.github.wboat.touchcat/.overlay.OtherService}",
            f"    app=ProcessRecord{{70ab12a {pid}:io.github.wboat.touchcat/u0a190}}", "    created=+25s started=false connections=0",
            "  * ServiceRecord{70a333d u0 io.github.wboat.touchcat/.overlay.ScrollFollowService}", "    app=null", "    created=+10s started=true connections=1",
            "  * ServiceRecord{70a443e u0 com.example.other/.overlay.CatService}", "    app=ProcessRecord{777 2000:com.example.other/u1123}",
            "    created=+10s started=true connections=0",
        ]) + "\n",
        "windows": "\n".join([
            "WINDOW MANAGER WINDOWS (dumpsys window windows)", "  Window #0: Window{c1 u0 TouchCat}",
            "    mOwnerUid=10190 mShowToUser=false package=io.github.wboat.touchcat", "  Window #1: Window{c2 u0 Notification Shade}",
            "    mOwnerUid=10002 package=com.android.systemui",
        ]) + "\n",
    }


class ParsingTests(unittest.TestCase):
    def test_self_contained_schema_fixtures(self):
        f = fixtures()
        self.assertIn("APP SUMMARY", f["pss"])
        self.assertIn("Current temperatures from HAL:\n    Temperature{", f["thermal"])
        self.assertIn("ServiceRecord{", f["services"])

    def test_pss_host_scale_only_matches_pid_and_excludes_system(self):
        f = fixtures(pid=1233, pss_kib=51200)
        self.assertEqual(parse_pss(f["pss"], 1233)[0]["label"], "Java Heap")
        self.assertAlmostEqual(sum(r["mib"] for r in parse_pss(f["pss"], 1233)), 50.0, places=5)
        with self.assertRaises(ValueError):
            parse_pss(f["pss"], 4100)
        with self.assertRaises(ValueError):
            parse_pss(f["pss"].replace("TOTAL PSS:    51200", "TOTAL PSS:    9"), 1233)
        self.assertIsNone(parse_pss("No process information available", 1233))
        self.assertIsNone(parse_pss("PID 1233\nTOTAL PSS: 1000K", 1233))

    def test_pss_unknown_report_not_summed_with_system(self):
        normal = fixtures()["pss"]
        self.assertIsNotNone(parse_pss(normal, 4100))
        with self.assertRaises(ValueError):
            parse_pss(normal + "\n" + normal, 4100)
        legacy = "** MEMINFO in pid 4100 [io.github.wboat.touchcat] **\n  1234K: io.github.wboat.touchcat (pid 4100)\n" \
                 "  Total PSS by process:\n  1234K: touchcat (pid 4100)\n    5678K: other (pid 22)"
        self.assertIsNone(parse_pss(legacy, 4100))
        with self.assertRaises(ValueError):
            parse_pss("PID: 999\nApp Summary\nJava Heap: 500\nTOTAL PSS: 500\n", 1)
        mixed = "App Summary\nJava Heap: 1024\nTOTAL PSS: 1024\n"
        self.assertEqual(parse_pss(mixed, 20)[0]["kib"], 1024)
        with self.assertRaises(ValueError):
            parse_pss("App Summary\nJava Heap: 1024K\nTOTAL PSS: 9999K\n", 20)
        with self.assertRaises(ValueError):
            parse_pss("PID: 20\nApp Summary\nJava Heap: 1024 (300 in 724)\nTOTAL PSS: 1024\n", 20)
        app = parse_sample({"process": "4100\n", "pss": normal, "thermal": "HAL Ready: false\n"}, started=0, finished=1)
        self.assertAlmostEqual(app["pss_mib"], 33.204, delta=0.002)
        self.assertEqual(app["health"], "partial")
        self.assertEqual({e["query"] for e in app["query_errors"]}, {"power", "services", "windows"})

    def test_battery_tenths_ece_and_raw_fields(self):
        f = fixtures()["power"]
        self.assertEqual(parse_power(f), {"level_pct": 71, "raw": {"voltage": 4412.0, "temperature": 321.0}})
        self.assertEqual(parse_power(f.replace("level: 71", "level: 45").replace("scale: 100", "scale: 200"))["level_pct"], 23)
        for unfixed in ("", f.replace("scale: 100\n", ""), f.replace("level: 71", "level: 101"), f.replace("scale: 100", "scale: 0")):
            with self.assertRaises(ValueError):
                parse_power(unfixed)

    def test_thermal_raw_aosp_hal_and_unknown(self):
        f = fixtures()["thermal"]
        self.assertEqual([(v["sensor"], v["raw"]) for v in parse_thermal(f)], [("cpu-0-0-0", 42.5), ("battery", 38100.0)])
        self.assertEqual(parse_thermal("HAL Ready: false\nCurrent temperatures from HAL:\nTemperature{mValue=90}"), [])
        self.assertIn("Current temperatures", f)
        thermal = parse_thermal("HAL Ready: true\nCurrent temperatures from HAL:\n    garbage\n")
        self.assertFalse(thermal)
        with self.assertRaises(ValueError):
            parse_thermal("unrelated output")
        # Some vendor dumps provide C in the Current temperatures table.
        table = "HAL Ready: true\nCurrent temperatures:\n  CPU:\n    cpu0: 42.2 C\n  BATTERY:\n    battery: 31.4\n"
        self.assertEqual([(r["sensor"], r["raw"]) for r in parse_thermal(table)], [("cpu0", 42.2), ("battery", 31.4)])
        self.assertEqual(parse_thermal("HAL Ready: false\nCurrent temperatures:\n cpu0: 20.0"), [])
        self.assertEqual(parse_thermal("HAL Ready: true\nCurrent temperatures:\n cpu0: 20.0\n"), [{"sensor":"cpu0","raw":20.0}])

    def test_service_identity_and_retained_only_whitelisted_flags(self):
        f = fixtures()["services"]
        reply = parse_sample(fixtures(), started=0, finished=2)
        rows = reply["services"]
        self.assertEqual(reply["service_count"], 2)
        self.assertEqual(len(rows), 2)
        self.assertEqual(rows[0], {
            "classes": ["io.github.wboat.touchcat.overlay.CatService"], "foreground": True, "uid": None,
            "app_attached": True,
        })
        self.assertEqual(rows[1]["classes"], ["io.github.wboat.touchcat.overlay.ScrollFollowService"])
        self.assertFalse(rows[1]["app_attached"])
        self.assertNotIn("io.github.wboat.touchcat.overlay.OtherService", {r["classes"][0] for r in rows})
        for record in rows:
            self.assertNotIn("Notification", json.dumps(record))
        self.assertEqual(parse_services("No services match: io.github.wboat.touchcat\nUse -h for help.", "io.github.wboat.touchcat"),
                         {"count": 0, "records": []})
        self.assertEqual(parse_services("Tracking services:\n{}", "io.github.wboat.touchcat")["count"], 0)
        self.assertEqual(parse_services("SERVICE " + PROCESS + "/.overlay.CatService 6b0 pid=4100\nRestarted=true", PROCESS)["records"], [])

    def test_android_15_overlay_and_service_headers(self):
        services = ('ACTIVITY MANAGER SERVICES (dumpsys activity services)\n'
                    f'  * ServiceRecord{{1aed24f u0 {PROCESS}/.overlay.CatService c:{PROCESS}}}\n'
                    '    isForeground=true foregroundId=1\n'
                    f'  * ServiceRecord{{45bd u0 org.example/.overlay.CatService c:{PROCESS}}}\n')
        rows = parse_services(services, PROCESS)['records']
        self.assertEqual(len(rows), 1)
        self.assertTrue(rows[0]['foreground'])
        self.assertEqual(rows[0]['classes'], [PROCESS+'.overlay.CatService'])
        windows = ('WINDOW MANAGER WINDOWS (dumpsys window windows)\n'
                   '  Window #5 Window{3b123eb u0 TouchCat}:\n'
                   f'    mOwnerUid=10148 showForAllUsers=false package={PROCESS} appop=SYSTEM_ALERT_WINDOW\n'
                   '  Window #6 Window{fa4 u0 TouchCat}:\n'
                   f'    mOwnerUid=20016 package={PROCESS}.other\n'
                   '  Window #7 Window{dad u0 TouchCat toy}:\n'
                   f'    mOwnerUid=10148 package={PROCESS}\n    mHasSurface=true\n')
        self.assertEqual(parse_windows(windows, PROCESS)['titles'], ['TouchCat', 'TouchCat toy'])

    def test_window_section_ownership_and_names(self):
        text = fixtures()["windows"]
        self.assertEqual(parse_windows(text, "io.github.wboat.touchcat"),
                         {"count": 1, "names": ["TouchCat"], "titles": ["TouchCat"]})
        text = text.replace("package=com.android.systemui", "package=io.github.wboat.touchcat")
        self.assertEqual(parse_windows(text, "io.github.wboat.touchcat")["count"], 2)
        unsafe = "WINDOW MANAGER WINDOWS\n  Window{1 u0 App} package=android.secret\n  Window{2 u0 Other}\n"
        self.assertEqual(parse_windows(unsafe, "io.github.wboat.touchcat")["count"], 0)
        self.assertEqual(parse_windows("WINDOW MANAGER WINDOWS (dumpsys window windows)\n", "io.github.wboat.touchcat")["count"], 0)
        with self.assertRaises(ValueError):
            parse_windows("Tracking other system information", "io.github.wboat.touchcat")

    def test_pid_shape_and_unknown_never_zero(self):
        self.assertEqual(parse_process("4100 io.github.wboat.touchcat\n", "io.github.wboat.touchcat"), 4100)
        with self.assertRaises(ValueError):
            parse_process("4100 4101\n", "io.github.wboat.touchcat")
        self.assertIsNone(parse_process("4100 other.package\n", "io.github.wboat.touchcat"))
        self.assertIsNone(parse_process("4100 unrelated", "io.github.wboat.touchcat"))
        for bad in ("4100 io.github.wboat.touchcat\n4200 io.github.wboat.touchcat", "error x", "4100/other"):
            with self.assertRaises(ValueError):
                parse_process(bad, "io.github.wboat.touchcat")

    def test_changes_and_failures(self):
        base = parse_sample(fixtures(), started=10, finished=12, prev_pid=4099)
        self.assertEqual(base["health"], "alive")
        self.assertEqual(base["process_change"], "replaced")
        self.assertEqual(base["service_count"], 2)
        broken = copy.deepcopy(fixtures())  # noqa: F841
        record = parse_sample({"process": "soak-error: connection lost", "pss": "", "thermal": "", "power": "", "services": "", "windows": ""}, started=0, finished=1)
        self.assertEqual(record["health"], "unobserved")
        self.assertIsNone(record["pss_mib"])
        self.assertIsNone(record["battery_level_pct"])
        self.assertEqual(record["services"], [])
        dead = fixtures()
        dead["process"] = ""
        dead["pss"] = ""
        dead["services"] = "ACTIVITY MANAGER SERVICES (dumpsys activity services)\n"
        dead["windows"] = dead["windows"].replace("package=io.github.wboat.touchcat", "package=com.example.system")
        stopped = parse_sample(dead, started=0, finished=1)
        self.assertEqual(stopped["health"], "absent")
        self.assertEqual(stopped["service_count"], 0)
        self.assertEqual(stopped["services"], [])
        self.assertNotIn("pss", {e["query"] for e in stopped["query_errors"]})
        blank = parse_sample({q.name: "" for q in build_queries()}, started=0, finished=1)
        self.assertEqual(blank["health"], "unobserved")
        self.assertEqual(set(build_queries()), {build_queries()[i] for i in range(6)})

    def test_runtime_duration_parsing(self):
        for hours in (8, 24, 72):
            self.assertEqual(parse_duration(f"{hours}h"), hours)
        self.assertEqual(parse_duration("ms:1500"), 1.5 / 3600)
        self.assertEqual(parse_interval("1s"), 1)
        for bad in ("0", "-2", "nan", "inf", "abc"):
            with self.assertRaises(ValueError):
                parse_duration(bad)
            with self.assertRaises(ValueError):
                parse_interval(bad)


class Clock:
    def __init__(self):
        self.n = 0.0
        self.sleeps = []

    def __call__(self):
        return self.n

    def sleep(self, seconds):
        self.sleeps.append(seconds)
        self.n += seconds


class Responses:
    def __init__(self, mapping=None, broken=False, delay=0.0):
        self.clock = Clock()
        self.calls = []
        self.mapping = mapping or fixtures()
        self.broken = broken
        self.delay = delay
        self.reads = 0

    def __call__(self, argv, **kw):
        self.calls.append((argv, kw["timeout"]))
        self.clock.n += self.delay
        key = argv[-1]
        if self.broken:
            return subprocess.CompletedProcess(argv, 1, "", "adb.exe: device offline\nerror: unexpected secret text")
        if "devices" in argv:
            output = "List of devices attached\nABC123\tdevice\n"
            return subprocess.CompletedProcess(argv, 0, output, "")
        if "pidof" in argv:
            reply = self.mapping["process"]
        elif "meminfo" in argv:
            reply = self.mapping["pss"]
        elif "thermalservice" in argv:
            reply = self.mapping["thermal"]
        elif "battery" in argv:
            reply = self.mapping["power"]
        elif "activity" in argv:
            reply = self.mapping["services"]
        else:
            reply = self.mapping["windows"]
        if callable(reply):
            reply = reply(kw["timeout"])
        if isinstance(reply, subprocess.CompletedProcess):
            return reply
        return subprocess.CompletedProcess(argv, 0, reply, "")


class FakeReadOnly:
    def __init__(self, sample_factory):
        self.sample_factory = sample_factory
        self.calls = 0

    def sample(self, *, prev_pid=None, timeout=None):
        self.calls += 1
        return self.sample_factory(self.calls, prev_pid), 0.0


class CollectionTests(unittest.TestCase):
    def test_read_only_exact_commands_serial_and_timeout(self):
        fake = Responses(delay=0.2)
        adb = AdbReadOnly(serial="ABC123", sample_timeout=1.6, runner=fake,
                          clock=fake.clock, wall=lambda: 1_800_000_000.125)
        reply, started = adb.sample()
        calls = [a for a, _ in fake.calls]
        self.assertEqual(calls[1], ["adb", "-s", "ABC123", "shell", "pidof", "io.github.wboat.touchcat"])
        self.assertEqual(calls[2][3:], ["shell", "dumpsys", "meminfo", "io.github.wboat.touchcat"])
        self.assertEqual(calls[0][1:], ["-s", "ABC123", "devices"])
        self.assertEqual([next(v for v in a[1:] if v in ("devices", "pidof", "dumpsys")) for a in calls], ["devices", "pidof", "dumpsys", "dumpsys", "dumpsys", "dumpsys", "dumpsys"])
        self.assertTrue(all(";" not in " " .join(a) and "settings" not in a for a in calls))
        self.assertTrue(all(timeout <= 1.6 for _, timeout in fake.calls))
        self.assertEqual(reply["health"], "alive")
        self.assertEqual(reply["at_utc"], "2027-01-15T08:00:00.125+00:00")
        self.assertLessEqual(fake.clock.n, 1.6)

    def test_timeout_zero_and_unavailable(self):
        fake = Responses(delay=30)
        adb = AdbReadOnly(runner=fake, clock=fake.clock, wall=lambda: 100.0, sample_timeout=1)
        reply, started = adb.sample(timeout=1)
        self.assertEqual(reply["health"], "unobserved")
        self.assertEqual(reply["query_errors"][0]["error"], "query timeout")
        # If an individual read overruns the clock, only the devices query ran
        # before the deadline closed; mock is not replaying uncertain input.
        tiny = Responses(delay=10)
        short = AdbReadOnly(runner=tiny, sample_timeout=.5, clock=tiny.clock, wall=lambda: 100.0).sample()
        self.assertEqual(short[0]["health"], "unobserved")
        self.assertEqual(len(tiny.calls), 1)
        self.assertIn("error", AdbReadOnly(runner=devlist_lambda(), sample_timeout=.5).devices())
        unavailable = AdbReadOnly(runner=lambda argv, **kw: (_ for _ in ()).throw(OSError("not found"))).devices()
        self.assertIn("adb unavailable", unavailable[1])

    def test_unavailable_and_disconnected_are_not_false_absence(self):
        def raising(argv, **kw):
            raise OSError("spawn blocked")
        noadb = AdbReadOnly(runner=raising, sample_timeout=1, clock=Clock(), wall=lambda: 1_800_000_000.125)
        self.assertEqual(noadb.devices()[0], "error")
        record, started = noadb.sample()
        self.assertNotEqual(record["health"], "absent")
        self.assertEqual(record["query_errors"][0]["error"], "adb unavailable (OSError)")
        self.assertEqual(started, 1_800_000_000.125)
        devlist = lambda lines, code=0: lambda argv, **kw: subprocess.CompletedProcess(argv, code, lines, "")
        no_device = AdbReadOnly(runner=devlist("List of devices attached\n"))
        self.assertEqual(no_device.devices(), ("no-device", "no device or emulator connected"))
        denied = AdbReadOnly(runner=devlist("List of devices attached\nABC\tunauthorized\n"))
        self.assertEqual(denied.devices(), ("error", "one or more adb devices are unauthorized"))
        multi = AdbReadOnly(runner=devlist("List of devices attached\nABC\tdevice\nDEF\tdevice\n"))
        self.assertEqual(multi.devices()[0], "no-device")
        self.assertEqual(AdbReadOnly(runner=devlist("List of devices attached\nABC\tdevice\nDEF\tdevice\n"), serial="DEF").devices(), ("device", "DEF"))
        self.assertEqual(AdbReadOnly(runner=devlist("List of devices attached\nABC\tdevice\nDEF\tdevice\n"), serial="DEF").devices(),
                         ("device", "DEF"))
        offline = AdbReadOnly(runner=devlist("", 1))
        self.assertEqual(offline.devices()[0], "error")
        self.assertNotEqual(offline.sample()[0]["health"], "absent")
        self.assertNotIn("unexpected secret", str(AdbReadOnly(runner=Responses(broken=True)).sample()[0]))

    def test_disconnect_without_retrying_and_unknown_result(self):
        factory = Responses()
        def lost(argv, **kw):
            factory.calls.append((argv, kw["timeout"]))
            if "devices" in argv:
                return subprocess.CompletedProcess(argv, 0, "List of devices attached\nABC\tdevice\n", "")
            if "pidof" in argv:
                return subprocess.CompletedProcess(argv, 1, "", "error: device offline")
            raise AssertionError("must not execute deep dumps after transport loss")
        record, _ = AdbReadOnly(runner=lost).sample()
        self.assertEqual(len(factory.calls), 2)
        self.assertEqual(len(record["query_errors"]), 5)
        self.assertEqual(record["health"], "unobserved")
        self.assertIn("connection lost or device offline",
                      next(e["error"] for e in record["query_errors"] if e["query"] == "windows"))

    def test_schedule_dropouts_pid_change_and_finite_modes(self):
        factories = [FakeReadOnly(lambda i, p: parse_sample(fixtures(), started=100+i, finished=101+i, prev_pid=p))]
        sleeps = []
        with tempfile.TemporaryDirectory() as td:
            out = Path(td) / "test"
            clock = Clock()
            seen = {}
            def immediate_sample(pid, p):
                fx = fixtures(pid=pid)
                return parse_sample(fx,
                                    started=100.0+pid, finished=101.0+pid, prev_pid=p)
            def slep(seconds):
                sleeps.append((clock.n, seconds))
                clock.n += seconds
            result = collect(FakeReadOnly(immediate_sample), hours=72, interval_s=3600,
                             out=out, sample_timeout=2, monotonic=clock, sleeper=slep)
            self.assertEqual(result["samples"], 73)
            self.assertEqual(result["duration_state"], "nominal")
            self.assertEqual(result["process"]["pid_changes"], 72)
            self.assertEqual(result["process"]["same_pid_observations"], 0)
            self.assertEqual(result["states"]["alive"], 73)
            self.assertAlmostEqual(result["pss"]["total_mib"]["mean"], 34000 / 1024, delta=0.002)
            self.assertEqual(result["pss"]["total_mib"]["n"], 73)
            cpu_rows = [row for row in result["temperature"] if row["sensor"] == "cpu-0-0-0"]
            self.assertEqual(len(cpu_rows), 1)
            self.assertEqual(cpu_rows[0]["mean"], 42.5)
            self.assertEqual(cpu_rows[0]["unit"], "reported-raw")
            self.assertAlmostEqual(result["pss"]["per_row_mib"]["Java Heap"]["mean"], 34000 / 2 / 1024, delta=0.002)
            self.assertEqual(result["battery_level_pct"]["mean"], 71)
            self.assertEqual(result["services"]["by_class_observed_present"]["io.github.wboat.touchcat.overlay.CatService"], 73)
            self.assertEqual(result["windows"]["by_title_observed_present"]["TouchCat"], 73)
            self.assertEqual(clock.n, 72 * 3600)
            self.assertEqual(sleeps[-1][0], 71 * 3600)
            self.assertEqual(round(sum(seconds for _, seconds in sleeps)), 72 * 3600)
            self.assertLessEqual(record_path(out).stat().st_size, 400_000)
            self.assertEqual(result, summarize(out))
            with self.assertRaises(FileExistsError):
                collect(factories[0], hours=.001, interval_s=1, out=out)

    def test_no_device_keeps_records_and_orphan_summary_unknown(self):
        fake = AdbReadOnly(runner=lambda argv, **kw: subprocess.CompletedProcess(argv, 0, "List of devices attached\n", ""))
        clock = Clock()
        with tempfile.TemporaryDirectory() as td:
            out = Path(td) / "nod"
            result = collect(fake, hours=8, interval_s=3600, out=out, monotonic=clock, sleeper=clock.sleep)
            self.assertEqual(result["states"]["unobserved"], 9)
            self.assertEqual(result["duration_state"], "nominal")
            self.assertEqual(result["pss"]["total_mib"], {"n": 0, "mean": None, "min": None, "max": None, "median": None})
            self.assertEqual(result["services"]["verified_absent"], 0)
            self.assertEqual(result["battery_level_pct"]["n"], 0)
            self.assertTrue(any("query failures" in t for t in result["caveats"]))
        with tempfile.TemporaryDirectory() as td:
            out = Path(td)
            result = summarize(out)
            self.assertEqual(result["duration_state"], "unspecified")
            self.assertIsNone(result["observed_span_s"])
            self.assertEqual(result["samples"], 0)
            result = summarize(out, expected_hours=24)
            self.assertEqual(result["duration_state"], "incomplete")
            self.assertEqual(result["run_state"], "completed-records-only")

    def test_sampling_slowdown_does_not_falsely_complete(self):
        clock = Clock()
        def slow(i, p):
            clock.n += 4000
            return parse_sample(fixtures(), started=0, finished=4000)
        with tempfile.TemporaryDirectory() as td:
            out = Path(td)
            result = collect(FakeReadOnly(slow), hours=8, interval_s=3600, out=out, monotonic=clock, sleeper=clock.sleep, max_runs=3)
            self.assertEqual(result["samples"], 3)
            self.assertEqual(result["run_state"], "sample-limit")
            self.assertEqual(result["duration_state"], "incomplete")
            self.assertEqual(result["pss"]["total_mib"]["n"], 3)
            self.assertEqual(result["states"]["alive"], 3)

    def test_cli_summary_and_preview_not_started(self):
        with tempfile.TemporaryDirectory() as td:
            out = Path(td)
            (out / "run.json").write_text(json.dumps({"schema": 1, "state": "complete", "requested_hours": 24}))
            (out / "samples.jsonl").write_text(json.dumps({"schema": 1, "elapsed_s": 4, "host_monotonic_s": 4.5, "pss_mib": 50, "health": "alive", "pid": 44}) + "\n")
            self.assertEqual(main(["summarize", "--out", str(out), "--hours", "8h"]), 0)
            self.assertEqual(summarize(out, expected_hours=8)["duration_state"], "incomplete")
            self.assertEqual(summarize(out)["requested_hours"], 24)
            summary_path(out).unlink()
            with Hedged():
                self.assertEqual(main(["run", "--hours", "0", "--out", str(out)]), 2)
                self.assertEqual(main(["run", "--interval", "-1", "--out", str(out)]), 2)
            self.assertFalse(summary_path(out).exists())


def devlist_lambda():
    return lambda argv, **kw: subprocess.CompletedProcess(argv, 1, "", "error: cannot connect to daemon")


class Hedged:
    """Patch only subprocess entry; prevents accidental actual device invocation."""
    def __enter__(self):
        self.ctx = patch("subprocess.run", side_effect=AssertionError("attempted real adb"))
        return self.ctx.__enter__()

    def __exit__(self, *args):
        return self.ctx.__exit__(*args)


if __name__ == "__main__":
    unittest.main()
