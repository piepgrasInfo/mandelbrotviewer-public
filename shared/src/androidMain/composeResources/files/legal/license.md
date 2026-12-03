# MIT License

Copyright (c) 2026 piepgras.info

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.

## Third-party notices

Mandelbrot Viewer is licensed under the MIT License. It builds on the
libraries below, each under its own licence, and it ships nine photographs that
are not its own.

No library is vendored into this repository. Every one is resolved by Gradle
from Maven Central or Google's repository, and the version in force is the one
in `gradle/libs.versions.toml`.

### Shipped in the app

| Component | Licence |
| --- | --- |
| Kotlin standard library, `kotlinx.coroutines`, `kotlinx.serialization` (JetBrains) | Apache-2.0 |
| AndroidX `core-ktx`, `activity-compose`, `lifecycle-*` | Apache-2.0 |
| Jetpack Compose `ui`, `ui-graphics`, `material3`, `material-icons-extended` | Apache-2.0 |

### Build and test only, not distributed

| Component | Licence |
| --- | --- |
| Android Gradle Plugin, Kotlin Compose and serialization plugins, Gradle | Apache-2.0 |
| Compose tooling and `ui-test`, AndroidX Test, Espresso, `kotlinx-coroutines-test` | Apache-2.0 |
| JUnit 4 (`junit:junit`) | EPL-1.0 |

**Apache-2.0 components combine freely with an MIT project.** Each keeps its own
notice. Anyone redistributing a build should carry those notices along. Apache-2.0
also asks that any `NOTICE` file a component ships be kept with it. The licence
text is at https://www.apache.org/licenses/LICENSE-2.0.

**JUnit is EPL-1.0** and used only for tests. It is never part of a distributed
build.

### Photographs

The "In depth" mathematics article shows portraits of nine mathematicians. They
are **not** covered by the MIT License. Each is the work of its photographer and
is included under its own licence, as below. They are in
`shared/src/commonMain/composeResources/files/math/img/people/`,
scaled and recompressed to ship inside the app and otherwise unaltered.

- **Pierre Fatou** (`fatou.jpg`). Photographer unknown; public domain.
  https://commons.wikimedia.org/wiki/File:Pierre_Fatou.jpg
- **Gaston Julia, with Gustav Herglotz** (`julia.jpg`). Konrad Jacobs, Erlangen; CC BY-SA 2.0 DE.
  https://commons.wikimedia.org/wiki/File:Gustav_Herglotz,_Gaston_Julia.jpeg
- **Benoît Mandelbrot** (`mandelbrot.jpg`). Rama; CC BY-SA 2.0 FR.
  https://commons.wikimedia.org/wiki/File:Benoit_Mandelbrot_mg_1804-d.jpg
- **Adrien Douady** (`douady.jpg`). George Bergman; CC BY-SA 4.0.
  https://commons.wikimedia.org/wiki/File:Adrien_Douady_1968_(headshot).jpg
- **John H. Hubbard** (`hubbard.jpg`). Mathematisches Forschungsinstitut Oberwolfach; CC BY-SA 2.0 DE.
  https://commons.wikimedia.org/wiki/File:John_H._Hubbard_(2011).jpg
- **Heinz-Otto Peitgen** (`peitgen.jpg`). Peter Rigaud; CC BY-SA 3.0 DE.
  https://commons.wikimedia.org/wiki/File:Professor_Heinz-Otto_Peitgen.jpg
- **Tan Lei** (`tanlei.jpg`). Renate Schmid, © Mathematisches Forschungsinstitut Oberwolfach; CC BY-SA 2.0 DE.
  https://commons.wikimedia.org/wiki/File:Tan_Lei.jpg
- **Mitsuhiro Shishikura** (`shishikura.jpg`). Renate Schmid, © Mathematisches Forschungsinstitut Oberwolfach; CC BY-SA 2.0 DE.
  https://commons.wikimedia.org/wiki/File:Mitsuhiro_Shishikura.jpg
- **Jean-Christophe Yoccoz** (`yoccoz.jpg`). Renate Schmid, © Mathematisches Forschungsinstitut Oberwolfach; CC BY-SA 2.0 DE.
  https://commons.wikimedia.org/wiki/File:Jean-Christophe_Yoccoz.jpg

The licence texts are at https://creativecommons.org/licenses/by-sa/2.0/de/deed.en,
https://creativecommons.org/licenses/by-sa/2.0/fr/deed.en,
https://creativecommons.org/licenses/by-sa/3.0/de/deed.en and
https://creativecommons.org/licenses/by-sa/4.0/.

**The credits are a condition of the licence, not decoration.** The app shows
each one under its photograph and again in the article's Figures table. A fork
that keeps the photographs has to keep the credits with them. A fork that does
not want that obligation can delete the nine files and the lines in
`mathematics.md` that show them. The article still reads without them.

**ShareAlike applies to the photographs, not to the app.** An app that shows a
CC BY-SA photograph unaltered is a collection that contains it, not an
adaptation of it. The photograph stays under its licence and everything around
it stays under the MIT License. If you edit one of these photographs, your
edited version has to be released under the same CC licence.

### Everything else

Everything else in the repository is the project's own work under the MIT
License. That covers every rendered figure, plot and animated diagram in the
mathematics articles, which are drawn by the app's own engine or by
`scripts/MathFigures.java`. It also covers the
article text, the launcher icon sources in `art/` and the store artwork.
No font is embedded in the app.

The MIT License is a copyright licence and grants no trademark rights. **The
name "Mandelbrot Viewer", and the icon and store artwork as identifiers of this
app,** are not licensed for branding a redistributed build. See section 4 of the
Terms of Service, and the README's "Name and artwork" section.
