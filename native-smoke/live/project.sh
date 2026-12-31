# Settings of this mod project for the starsector-dev skill (smoke.sh checks, run-live-checks.sh --project).
# The runner sources this file in bash: plain assignments and the two functions, nothing else.

# slot owner, shown in smoke.sh status: letters, digits, '.', '_' and '-'
OWNER=command_deck

# ids (mod_info.json "id") of mods to enable besides this one.
# Includes lw_console (Console Commands) to prove clean coexistence and allow console spot-checks.
DEPS=(lw_lazylib patchlib staruilib lw_console)

# the mod's own Java package, so the profile report covers and warns about its code
PROFILE_PKG=org.starficz.commanddeck

# the check mod: a copy of the skill's templates/live-check-mod with this project's 9 test groups
CHECK_DIR="$PROJECT/native-smoke/live/check-mod"

# Build a test-only CommandDeck.jar containing src/ + native-smoke/live/kotlin/*.kt into a per-slot
# directory next to $STAGE, never touching the committed jars/CommandDeck.jar or checkout build/.
# Safe for concurrent --shards 3 execution because each slot writes strictly inside its own $STAGE-build folder.
stage_mod() {
    local jar="${STAGE%/}-build/CommandDeck.jar"
    mkdir -p "${STAGE%/}-build" || return 1
    powershell.exe -NoProfile -ExecutionPolicy Bypass \
        -File "$(cygpath -w "$PROJECT/native-smoke/live/build-jar.ps1")" \
        -OutJar "$(cygpath -w "$jar")" || return 1
    bash "$LIVE_SCRIPTS/stage-mod.sh" "$PROJECT" "$STAGE" "$jar"
}
