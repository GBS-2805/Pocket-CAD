#!/usr/bin/env python3
"""Emit GitHub Actions error annotations for failed JUnit tests and test logs."""
import glob
import os
import sys
import xml.etree.ElementTree as ET


def main() -> int:
    xml_paths = []
    for root in ("app/build/outputs/androidTest-results", "app/build/test-results"):
        xml_paths.extend(glob.glob(root + "/**/*.xml", recursive=True))

    test_failures = []
    for path in sorted(set(xml_paths)):
        try:
            tree = ET.parse(path)
        except Exception:
            continue
        for case in tree.getroot().iter("testcase"):
            for tag in ("failure", "error"):
                node = case.find(tag)
                if node is None:
                    continue
                message = (node.get("message") or node.text or "failed").strip()
                message = " ".join(message.split())[:700]
                name = f"{case.get('classname', '?')}.{case.get('name', '?')}"
                test_failures.append((name, message))
                break

    for name, message in test_failures[:10]:
        print(f"::error title={name}::{message}")

    log_failures = []
    keywords = (
        "FAILED",
        "AssertionError",
        "Exception",
        "FAILURE:",
        "What went wrong",
        "Caused by:",
        "No tests found",
        "Process completed",
        "Could not find",
        "Execution failed",
        "error:",
    )
    for pattern in sys.argv[1:]:
        for path in glob.glob(pattern):
            if not os.path.isfile(path):
                continue
            try:
                lines = open(path, errors="replace").read().splitlines()
            except OSError:
                continue
            hits = [line for line in lines if any(key in line for key in keywords)]
            for line in hits[-10:]:
                log_failures.append((os.path.basename(path), line[:700]))

    for title, line in log_failures[:10]:
        print(f"::error title=Log {title}::{line}")

    if not test_failures and not log_failures:
        tails = []
        for pattern in sys.argv[1:]:
            for path in glob.glob(pattern):
                if not os.path.isfile(path):
                    continue
                try:
                    lines = [line.strip() for line in open(path, errors="replace").read().splitlines() if line.strip()]
                except OSError:
                    continue
                for line in lines[-8:]:
                    tails.append((os.path.basename(path), line[:700]))
        for title, line in tails[-8:]:
            print(f"::error title=Log tail {title}::{line}")
        if not tails:
            print(
                "::error title=CI diagnostics::No JUnit XML failure or log line was found; "
                "check the uploaded reports artifact."
            )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
