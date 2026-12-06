---
name: nestlin-release
description: Prepare, build, publish, or repeat a Nestlin GitHub release with validated runtime-bundled desktop assets. Use for Nestlin release requests, release retries, draft publication, or release asset verification.
---

# Nestlin release

Read [docs/RELEASING.md](../../../docs/RELEASING.md) as the process authority. This skill is the operational checklist for executing that process. Several machines also have unrelated generic `release` skills; confirm that any additional release guidance belongs to Nestlin before using it.

## Procedure

1. Establish the target. Inspect git status, current branch, remotes, the default branch, existing git tags, and GitHub releases. Record the requested version, candidate source commit, and any pre-existing draft. Treat every pre-existing draft asset as suspect until the replacement asset inventory is complete. Completion means the requested tag is unused in git and the draft state is written down.
2. Base the candidate on the default branch. Stay inside the active worktree. If it contains an unrelated side branch, create the release branch from the fetched default branch inside that same worktree after preserving existing work.
3. Prepare `docs/releases/vX.Y.Z.md` with concrete highlights, download instructions, known limitations, and save compatibility. The save-compatibility lines must match `SaveState.VERSION` and `MIN_SUPPORTED_VERSION` exactly. Run `python tools/release.py validate vX.Y.Z`. Completion means validation passes with no placeholder text.
4. Run the local gates:

   ```text
   python tools/test_release.py
   python tools/docs_lint.py
   ./gradlew build validateTaskGraph --warning-mode=fail
   ./gradlew testNativeRa -x fetchNativeRa --warning-mode=fail
   python tools/release.py native-tests
   git diff --check
   ```

   When the host matches a release platform and has JDK 21 plus a C compiler, also run `python tools/release.py package vX.Y.Z <host-platform>` and inspect the produced archive for launcher, bundled runtime, user documentation, license material, native manifest, and absence of ROMs or user data. Completion means every mandatory gate passes and optional evidence is accurately labelled.
5. Commit the release preparation, push the branch, open a PR, and dispatch the four-platform dry run:

   ```text
   gh workflow run build.yml --ref <candidate-branch> -f tag=vX.Y.Z -f dry_run=true
   ```

   Completion means PR checks are green, every package leg passes, the PR records the dry-run URL, and the logs show native tests executed with zero skips/failures, packaged native smoke passing, rendering smoke reaching the expected nonblank ratio, and both macOS architectures passing.
6. Merge the PR. Fetch the default branch, resolve the exact merge commit, and tag only that commit as `vX.Y.Z`. Push the tag and monitor the tag-triggered Release workflow. Completion means the workflow source SHA equals the tag commit and every platform job passes.
7. Inspect the draft release before publication. The complete asset inventory is:

   ```text
   nestlin-vX.Y.Z-windows-x86_64.zip
   nestlin-vX.Y.Z-windows-x86_64.jar
   nestlin-vX.Y.Z-linux-x86_64.tar.gz
   nestlin-vX.Y.Z-linux-x86_64.jar
   nestlin-vX.Y.Z-macos-x86_64.tar.gz
   nestlin-vX.Y.Z-macos-x86_64.jar
   nestlin-vX.Y.Z-macos-aarch64.tar.gz
   nestlin-vX.Y.Z-macos-aarch64.jar
   rcheevos_facade-windows-x86_64.zip
   rcheevos_facade-linux-x86_64.zip
   rcheevos_facade-macos-universal.zip
   SHA256SUMS.txt
   ```

   The portable archives are the primary user downloads because they include Java. The platform-specific JARs are alternatives for users with Java 21. The `rcheevos_facade` archives are build-time integration assets. A bare `nestlin-all.jar` is stale skeleton-release inventory; after the complete replacement assets are present, remove it with `gh release delete-asset vX.Y.Z nestlin-all.jar -y`. Completion means the inventory matches exactly and `SHA256SUMS.txt` covers every asset.
8. Verify at least one published-candidate artifact on a matching host. Download and extract the archive, then run its bundled launcher with `nra-smoke`; use `Nestlin/Nestlin.exe nra-smoke` on Windows, `Nestlin/bin/Nestlin nra-smoke` on Linux, or `Nestlin.app/Contents/MacOS/Nestlin nra-smoke` on macOS. Interactive display, audio, controller, and manual RetroAchievements acceptance require a desktop session; label any unavailable manual evidence explicitly.
9. Publish only within the user's authorization. A request to create or ship the release authorizes publication after validation; a request only to prepare it ends at the PR or draft. Publish with `gh release edit vX.Y.Z --draft=false`, then verify `isDraft=false`, the title, notes, tag commit, asset inventory, and a sample download URL.
10. Report the release URL, version, source commit, checks actually run, artifact verification, and remaining manual-validation gaps. A draft or dry run is not a published release.

## Failure handling

- Infrastructure failure: retry the same existing tag with the Release workflow.
- Source failure: choose a new version and tag; published tags stay immutable.
- Missing native capability, skipped native tests, failed packaged smoke, or a broken archive blocks publication.
- Defective published release: publish a corrected release and document the affected version plus migration or rollback instructions.
