# vendor/maven

A local Maven repository with the two libraries of the plugins engine that are not on
Google's Maven or Maven Central. They used to come from `https://maven.aliucord.com/releases`,
which often answered CI with 502, so the files are kept here and `settings.gradle` reads them
from this folder. `io.github.vvb2060.ndk:dobby:1.2`, which Aliuhook also needs, still comes
from Maven Central.

| Library | Version | File | SHA-256 | License |
|---|---|---|---|---|
| `com.aliucord:Aliuhook` | 1.1.4 | `Aliuhook-1.1.4.aar` | `d3ca4a36866a7fd6709e25463484bbd10b47fb298b36bb499d91a8cac662c714` | see the library's source repository |
| `com.aliucord.lsplant:lsplant` | 6.4-aliucord.4 | `lsplant-6.4-aliucord.4.aar` | `9d6ecdd1831aac009d9325937efee94ca47363854d347d6d4142725ec97ecae2` | LGPL-3.0 (from its `.pom`) |

The `.aar`, `.pom` and `.module` files are byte for byte the published ones; the SHA-256 values
match the ones in the published `.module` files.

To update: put the new version's `.aar`, `.pom` and `.module` next to these in the same
`group/artifact/version` layout, change the version in `TMessagesProj/build.gradle`, and
update this table.
