#!/usr/bin/env python3
"""Tells installed apps about a release: raises the version in update.json. Run by the release workflow.

usage: announce-release.py 1.2.3
"""
import json, pathlib, sys

file = pathlib.Path(__file__).resolve().parent.parent / "update.json"
name = sys.argv[1]
major, minor, patch = map(int, name.split("."))
code = major * 10000 + minor * 100 + patch  # as in app/build.gradle.kts
data = json.loads(file.read_text(encoding="utf-8"))
if code > data["versionCode"]:  # building an old release again changes nothing
    data.update(versionCode=code, versionName=name)
    file.write_text(json.dumps(data, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
