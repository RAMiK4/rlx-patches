#!/usr/bin/env bash
# Numbers of the open issues the sync workflow opened, newest first.
set -euo pipefail

gh issue list --state open --app github-actions --limit 100 --json number,title \
  --jq '[.[] | select(.title | test("^Sync with Morphe .* needs a person$"))] | sort_by(-.number) | .[].number'
