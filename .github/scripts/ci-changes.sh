#!/usr/bin/env bash
set -euo pipefail

ALL_MODULE_TASKS=(
  ":core:common:test"
  ":core:model:test"
  ":core:preferences:testDebugUnitTest"
  ":core:network:testDebugUnitTest"
  ":core:storage:testDebugUnitTest"
  ":core:database:testDebugUnitTest"
  ":core:navigation:testDebugUnitTest"
  ":domain:chapter:testDebugUnitTest"
  ":extension-abi:testDebugUnitTest"
)

emit_outputs() {
  local run_module_tests="$1"
  local module_test_tasks="$2"
  local run_app="$3"
  local reason="$4"

  echo "ci-changes: reason=${reason}"
  echo "run_module_tests=${run_module_tests}"
  echo "module_test_tasks=${module_test_tasks}"
  echo "run_app=${run_app}"

  if [[ -n "${GITHUB_OUTPUT:-}" ]]; then
    {
      echo "run_module_tests=${run_module_tests}"
      echo "module_test_tasks=${module_test_tasks}"
      echo "run_app=${run_app}"
    } >> "$GITHUB_OUTPUT"
  fi
}

emit_all() {
  local reason="$1"
  local IFS=' '
  emit_outputs "true" "${ALL_MODULE_TASKS[*]}" "true" "$reason"
}

get_changed_files() {
  if [[ -n "${BASE_SHA:-}" && -n "${HEAD_SHA:-}" ]]; then
    if git merge-base "$BASE_SHA" "$HEAD_SHA" >/dev/null 2>&1; then
      git -c core.quotepath=false diff --name-only --no-renames "${BASE_SHA}...${HEAD_SHA}"
      return $?
    fi
  fi

  # GitHub pull_request checkouts use a synthetic merge commit whose HEAD^1 is the base branch.
  if git rev-parse --verify HEAD^2 >/dev/null 2>&1; then
    git -c core.quotepath=false diff --name-only --no-renames HEAD^1 HEAD
    return $?
  fi

  return 1
}

event_name="${GITHUB_EVENT_NAME:-}"
if [[ -n "$event_name" && "$event_name" != "pull_request" ]]; then
  emit_all "event=${event_name}"
  exit 0
fi

if ! changed_files="$(get_changed_files)"; then
  emit_all "git-diff-failed"
  exit 0
fi

if [[ -z "$changed_files" ]]; then
  emit_all "empty-diff"
  exit 0
fi

t_core_common=false
t_core_model=false
t_core_preferences=false
t_core_network=false
t_core_storage=false
t_core_database=false
t_core_navigation=false
t_domain_chapter=false
t_extension_abi=false
run_app=false

while IFS= read -r file; do
  if [[ -z "$file" ]]; then
    continue
  fi
  case "$file" in
    docs/*|*.md|.github/readme-images/*|.github/ISSUE_TEMPLATE/*|.github/FUNDING.yml|.github/workflows/codacy.yml|.github/workflows/weblate_pr.yml|.github/workflows/build_push.yml|LICENSE|.agents/*|.editorconfig)
      ;;
    core/common/*)
      t_core_common=true
      t_core_model=true
      t_core_preferences=true
      t_core_network=true
      t_core_storage=true
      t_core_database=true
      t_core_navigation=true
      t_domain_chapter=true
      run_app=true
      ;;
    core/model/*)
      t_core_model=true
      t_core_preferences=true
      t_core_network=true
      t_core_storage=true
      t_core_database=true
      t_domain_chapter=true
      run_app=true
      ;;
    extension-abi/*)
      t_extension_abi=true
      t_core_network=true
      t_core_storage=true
      t_domain_chapter=true
      run_app=true
      ;;
    core/preferences/*)
      t_core_preferences=true
      t_core_network=true
      t_core_storage=true
      run_app=true
      ;;
    core/network/*)
      t_core_network=true
      run_app=true
      ;;
    core/storage/*)
      t_core_storage=true
      run_app=true
      ;;
    core/database/*)
      t_core_database=true
      run_app=true
      ;;
    core/navigation/*)
      t_core_navigation=true
      run_app=true
      ;;
    core/ui/*)
      run_app=true
      ;;
    domain/chapter/*)
      t_domain_chapter=true
      run_app=true
      ;;
    app/*)
      run_app=true
      ;;
    build.gradle.kts|settings.gradle.kts|gradle.properties|gradlew|gradlew.bat|gradle/*|build-logic/*|.github/workflows/ci.yml|.github/scripts/ci-changes.sh|.github/runner-files/*)
      emit_all "build-or-ci:${file}"
      exit 0
      ;;
    *)
      emit_all "unrecognized:${file}"
      exit 0
      ;;
  esac
done <<< "$changed_files"

tasks=()
if [[ "$t_core_common" == "true" ]]; then tasks+=(":core:common:test"); fi
if [[ "$t_core_model" == "true" ]]; then tasks+=(":core:model:test"); fi
if [[ "$t_core_preferences" == "true" ]]; then tasks+=(":core:preferences:testDebugUnitTest"); fi
if [[ "$t_core_network" == "true" ]]; then tasks+=(":core:network:testDebugUnitTest"); fi
if [[ "$t_core_storage" == "true" ]]; then tasks+=(":core:storage:testDebugUnitTest"); fi
if [[ "$t_core_database" == "true" ]]; then tasks+=(":core:database:testDebugUnitTest"); fi
if [[ "$t_core_navigation" == "true" ]]; then tasks+=(":core:navigation:testDebugUnitTest"); fi
if [[ "$t_domain_chapter" == "true" ]]; then tasks+=(":domain:chapter:testDebugUnitTest"); fi
if [[ "$t_extension_abi" == "true" ]]; then tasks+=(":extension-abi:testDebugUnitTest"); fi

if [[ "${#tasks[@]}" -gt 0 ]]; then
  IFS=' '
  emit_outputs "true" "${tasks[*]}" "$run_app" "selective"
else
  emit_outputs "false" "" "$run_app" "selective"
fi
