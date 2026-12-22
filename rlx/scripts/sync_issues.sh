#!/usr/bin/env bash
# Numbers of the open issues the sync workflow opened, newest first.
set -euo pipefail

# The REST API: `gh issue list --app github-actions` finds none of them.
gh api "repos/${GITHUB_REPOSITORY:?}/issues?state=open&per_page=100" --jq '
  [.[] | select(.pull_request == null and .user.login == "github-actions[bot]")
       | select(.title | test("^Sync with Morphe .* needs a person$"))]
  | sort_by(-.number) | .[].number'
