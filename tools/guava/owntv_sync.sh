#!/usr/bin/env bash
# Guavaplayer: brings OwnTV's new versions into this fork, for the owner to approve.
#
# Run nightly by .github/workflows/owntv-sync.yml. It never touches main: it prepares a branch
# "owntv-sync" with OwnTV's changes merged into ours, rebuilds the Guavaplayer texts for OwnTV's engine,
# checks that it compiles, and opens a pull request — merging it (one button on GitHub) is the owner's
# approval, and the usual build then publishes the release.
#
# Which OwnTV version: OwnTV's main often already uses an engine (OwnTV_Core) not yet published, so it
# would not compile here. The script tries OwnTV's main first, then OwnTV's last "pin" (the last commit
# that set the engine version, which by definition builds with a published engine).
#
# On a conflict (OwnTV changed a line we changed too) it opens an issue instead, listing the files.
#
# Env: UPSTREAM_URL (OwnTV repo), GRADLE_TASK, GH_TOKEN, GITHUB_REPOSITORY.
set -uo pipefail

BRANCH=owntv-sync
REPO="$GITHUB_REPOSITORY"
git config user.name "github-actions[bot]"
git config user.email "41898282+github-actions[bot]@users.noreply.github.com"
git remote add upstream "$UPSTREAM_URL" 2>/dev/null || true
git fetch -q --no-tags upstream main
MAIN=$(git rev-parse HEAD)

say() { echo "::notice::$*"; }

open_issue() { # title, body — once: not again while the same title is open
  local title=$1 body=$2
  if gh issue list -R "$REPO" --state open --search "\"$title\" in:title" --json number --jq 'length' | grep -qv '^0$'; then
    say "Issue already open: $title"
  else
    gh issue create -R "$REPO" --title "$title" --body "$body" >/dev/null && say "Issue opened: $title"
  fi
}

compile() {
  chmod +x ./gradlew
  ./gradlew --no-daemon -q ":app:$GRADLE_TASK" >/tmp/owntv-build.log 2>&1
}

core_version() { sed -n 's/^owntvCore *= *"\(.*\)".*/\1/p' gradle/libs.versions.toml | head -n1; }

# Guavaplayer's names for OwnTV's texts, regenerated from the engine this version uses.
regen_overrides() {
  local ver; ver=$(core_version)
  rm -rf /tmp/owntv-core
  if ! git clone -q --depth 1 --branch "core-$ver" https://github.com/ahXN00/OwnTV_Core /tmp/owntv-core 2>/dev/null; then
    say "Engine sources core-$ver not found: Guavaplayer texts left as they were"
    return 0
  fi
  python3 tools/guava/gen_overrides.py /tmp/owntv-core/core/src/main/res >/dev/null
  git add -A app/src/main/res
  git diff --cached --quiet || git commit -q -m "Textes Guavaplayer pour le moteur OwnTV $ver"
}

# Our workflows stay ours (and the Actions token may not push workflow changes anyway).
keep_our_workflows() {
  git checkout "$MAIN" -- .github 2>/dev/null || true
  for f in $(git ls-files .github); do git cat-file -e "$MAIN:$f" 2>/dev/null || git rm -q "$f"; done
  git diff --cached --quiet || git commit -q -m "Garder les workflows Guavaplayer"
}

CONFLICTS=""
# 0 = merged and compiles, 1 = merged but does not compile, 2 = conflict.
try_target() {
  local target=$1 short; short=$(git rev-parse --short "$target")
  git checkout -q -B "$BRANCH" "$MAIN"
  if ! git merge -q --no-ff --no-edit -m "Mise à jour OwnTV ($short)" "$target" >/dev/null 2>&1; then
    for f in $(git diff --name-only --diff-filter=U); do
      case "$f" in
        .github/*) if git cat-file -e "$MAIN:$f" 2>/dev/null; then git checkout --ours -- "$f" && git add "$f"; else git rm -q "$f"; fi ;;
      esac
    done
    CONFLICTS=$(git diff --name-only --diff-filter=U)
    if [ -n "$CONFLICTS" ]; then git merge --abort; return 2; fi
    git commit -q --no-edit
  fi
  keep_our_workflows
  regen_overrides
  compile && return 0 || return 1
}

# Commits OwnTV once reverted here because they needed an unpublished engine: put back once it builds.
reapply_pending() {
  local marker=.guava/reapply-when-core-published
  [ -f "$marker" ] || return 0
  read -r from to <"$marker" || return 0
  git cat-file -e "$from" 2>/dev/null && git cat-file -e "$to" 2>/dev/null || return 0
  local before; before=$(git rev-parse HEAD)
  if git diff "$from" "$to" -- . ':(exclude).github' | git apply -3 --index >/dev/null 2>&1; then
    git rm -q "$marker"
    git commit -q -m "Réintégrer les nouveautés OwnTV qui attendaient le moteur publié"
    if compile; then say "Pending OwnTV changes re-applied"; return 0; fi
  fi
  git reset -q --hard "$before"
  compile || true
}

pin=$(git log -1 --format=%H -G'^owntvCore' upstream/main -- gradle/libs.versions.toml)
targets=()
for t in "$(git rev-parse upstream/main)" "$pin"; do
  [ -n "$t" ] || continue
  git merge-base --is-ancestor "$t" "$MAIN" && continue          # already in Guavaplayer
  [[ " ${targets[*]-} " == *" $t "* ]] && continue
  targets+=("$t")
done
if [ ${#targets[@]} -eq 0 ]; then say "Guavaplayer already has everything OwnTV published"; exit 0; fi

# Already proposed and still waiting for approval: nothing to redo.
if git ls-remote --exit-code -q origin "refs/heads/$BRANCH" >/dev/null 2>&1; then
  git fetch -q origin "$BRANCH"
  if git merge-base --is-ancestor "${targets[0]}" FETCH_HEAD 2>/dev/null \
     && gh pr list -R "$REPO" --head "$BRANCH" --state open --json number --jq 'length' | grep -qv '^0$'; then
    say "This OwnTV version is already waiting for approval"; exit 0
  fi
fi

for t in "${targets[@]}"; do
  try_target "$t"; rc=$?
  if [ $rc -eq 2 ]; then
    open_issue "Mise à jour OwnTV : conflit à régler" "OwnTV a modifié des fichiers que Guavaplayer modifie aussi ; la mise à jour automatique s'est arrêtée sans rien changer.

Version d'OwnTV : $UPSTREAM_URL/commit/$t

Fichiers en conflit :
$(echo "$CONFLICTS" | sed 's/^/- /')

À faire : demander à Claude de « regarder la mise à jour OwnTV »."
    exit 0
  fi
  if [ $rc -eq 0 ]; then
    [ "$t" = "$(git rev-parse upstream/main)" ] && reapply_pending
    git push -q -f origin "$BRANCH"
    news=$(git log --no-merges --format='- %s' "$MAIN..$t" | head -n 40)
    title="Mise à jour OwnTV $(date +%d/%m) — à valider"
    body="OwnTV a publié du nouveau ; cette branche l'ajoute à Guavaplayer, avec les textes Guavaplayer du moteur $(core_version). **La compilation a réussi.**

**Pour accepter :** bouton vert *Merge pull request* ci-dessous, puis *Confirm merge*. La build Guavaplayer se lance et la mise à jour arrive sur les appareils comme d'habitude.
**Pour refuser :** *Close pull request* (rien ne change).

Nouveautés d'OwnTV (en anglais) :
$news"
    if gh pr list -R "$REPO" --head "$BRANCH" --state open --json number --jq 'length' | grep -qv '^0$'; then
      gh pr edit -R "$REPO" "$BRANCH" --title "$title" --body "$body" >/dev/null && say "Pull request updated"
    elif gh pr create -R "$REPO" --base main --head "$BRANCH" --title "$title" --body "$body" >/dev/null 2>&1; then
      say "Pull request opened: $title"
    else
      # Actions may not open pull requests on this repo (Settings > Actions > General): one-click link instead.
      open_issue "$title" "$body

➡️ Ouvrir la demande de fusion en un clic : https://github.com/$REPO/compare/main...$BRANCH?expand=1"
    fi
    exit 0
  fi
  say "OwnTV $(git rev-parse --short "$t") does not compile here yet (its engine is probably not published): trying an older version"
done

# Not even OwnTV's last pin compiles with our changes: that needs a look.
open_issue "Mise à jour OwnTV : la compilation échoue" "Guavaplayer avec la dernière version publiée d'OwnTV ne compile pas ; rien n'a été changé.

Fin du journal de compilation :
\`\`\`
$(grep -E '^e: |error:|FAILURE|What went wrong' -A2 /tmp/owntv-build.log | head -n 40)
\`\`\`

À faire : demander à Claude de « regarder la mise à jour OwnTV »."
exit 0
