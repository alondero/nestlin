# Nestlin

NES emulator in Kotlin and JavaFX on JDK 21.

- `./gradlew test docsLint` runs the unit suite and every lint. Lint failures explain the rule they enforce.
- A green `test` skips all real-ROM, Mesen2, native-library and performance checks. After changing cartridge, timing or rendering code, run `./gradlew bootcheck -Prom=<rom>`, or tell the user no ROM was available.
- When hardware sources disagree, trust Mesen2's source, then the NESdev wiki, then the issue text.
- Reproduce a reported bug with a failing test before fixing it.
- If a mistake could recur, add a lint or test instead of a line here.
