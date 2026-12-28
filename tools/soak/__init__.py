"""Read-only TouchCat soak sampler and offline summaries.

Pure Python 3.9+, standard library only. No adb invocation at import, no watcher,
no device lifecycle administration, no install/shell/file operations on device.
"""
from .soak import (
    AdbReadOnly,
    PRESET_HOURS,
    PROCESS,
    QUERIES,
    build_queries,
    collect,
    load_records,
    parse_power,
    parse_process,
    parse_pss,
    parse_services,
    parse_thermal,
    parse_windows,
    record_path,
    summarize,
    summary_path,
)

__all__ = [
    "AdbReadOnly", "PRESET_HOURS", "PROCESS", "QUERIES", "build_queries", "collect", "load_records",
    "parse_power", "parse_process", "parse_pss", "parse_services", "parse_thermal",
    "parse_windows", "record_path", "summarize", "summary_path",
]
