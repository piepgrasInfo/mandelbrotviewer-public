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

Mandelbrot Viewer is licensed under the MIT License. It builds on the libraries below, each under its own licence, and it ships nine photographs that are not its own.

### Shipped in the app

| Component | Licence |
| --- | --- |
| Kotlin standard library, `kotlinx.coroutines`, `kotlinx.serialization` (JetBrains) | Apache-2.0 |
| Compose Multiplatform `runtime`, `foundation`, `ui`, `material3`, `components-resources`, `material-icons-extended`, `lifecycle` (JetBrains) | Apache-2.0 |
| Skiko (JetBrains) | Apache-2.0 |
| Skia, the graphics library Skiko is built on: Copyright (c) 2011 Google Inc. All rights reserved. | BSD-3-Clause |

**Apache-2.0 components combine freely with an MIT project.** Each keeps its own
notice. The licence text is at https://www.apache.org/licenses/LICENSE-2.0.

### Inside Skia and Skiko

Skiko links these libraries into the app, at the versions Skia pins for the release
Skiko 0.150.2 is built from. Each notice is the one in that library's own licence file.

| Component | Licence | Copyright |
| --- | --- | --- |
| ICU 74.2 | Unicode-3.0; older parts under the ICU licence | Copyright © 2016-2023 Unicode, Inc. · Copyright (c) 1995-2016 International Business Machines Corporation and others. All rights reserved. · Lao dictionary: Copyright (c) 2015 International Business Machines Corporation and others; Copyright (C) 2013 Brian Eugene Wilson, Robert Martin Campbell. · Burmese dictionary: Copyright (c) 2014 International Business Machines Corporation and others; Copyright (c) 2013, LeRoy Benjamin Sharon. · double-conversion: Copyright 2006-2011, the V8 project authors. All rights reserved. |
| HarfBuzz 13.1.0 | "Old MIT" (MIT-Modern-Variant) | below, with its licence |
| libpng 1.6.56 | libpng-2.0 | Copyright (c) 1995-2026 The PNG Reference Library Authors; Copyright (c) 2018-2026 Cosmin Truta; Copyright (c) 2000-2002, 2004, 2006-2018 Glenn Randers-Pehrson; Copyright (c) 1996-1997 Andreas Dilger; Copyright (c) 1995-1996 Guy Eric Schalnat, Group 42, Inc. |
| zlib 1.3.0.1 (Chromium's) | Zlib; the Chromium SIMD parts BSD-3-Clause | Copyright (C) 1995-2023 Jean-loup Gailly and Mark Adler · Copyright 2015 The Chromium Authors · Copyright (C) 2017 ARM, Inc. |
| Expat 2.7.4 | MIT (the same text as this app's licence above) | Copyright (c) 1998-2000 Thai Open Source Software Center Ltd and Clark Cooper; Copyright (c) 2001-2025 Expat maintainers |
| libjpeg-turbo 3.1.0 | IJG, BSD-3-Clause, Zlib | Copyright (C) 1991-2020, Thomas G. Lane, Guido Vollbeding · Copyright (C) 2009-2024 D. R. Commander · Copyright (C) 2015 Viktor Szathmáry |
| libwebp 1.4.0 | BSD-3-Clause, with the WebM patent grant | Copyright (c) 2010, Google Inc. All rights reserved. |
| Adobe DNG SDK 1.4.0 | DNG SDK License Agreement (Adobe) | Copyright 2006-2012 Adobe Systems Incorporated. All Rights Reserved. |
| piex | Apache-2.0 | Copyright 2015 Google Inc. |
| Wuffs 0.3.3 | Apache-2.0 | Copyright 2017 The Wuffs Authors. |

This software is based in part on the work of the Independent JPEG Group.

This product includes DNG technology under license by Adobe Systems Incorporated.

#### HarfBuzz

Copyright © 2010-2022 Google, Inc. · Copyright © 2015-2020 Ebrahim Byagowi ·
Copyright © 2019,2020 Facebook, Inc. · Copyright © 2012,2015 Mozilla Foundation ·
Copyright © 2011 Codethink Limited · Copyright © 2008,2010 Nokia Corporation and/or its
subsidiary(-ies) · Copyright © 2009 Keith Stribley · Copyright © 2011 Martin Hosken and SIL
International · Copyright © 2007 Chris Wilson · Copyright © 2005,2006,2020,2021,2022,2023
Behdad Esfahbod · Copyright © 2004,2007,2008,2009,2010,2013,2021,2022,2023 Red Hat, Inc. ·
Copyright © 1998-2005 David Turner and Werner Lemberg · Copyright © 2016 Igalia S.L. ·
Copyright © 2022 Matthias Clasen · Copyright © 2018,2021 Khaled Hosny ·
Copyright © 2018,2019,2020 Adobe, Inc · Copyright © 2013-2015 Alexei Podtelezhnikov

Permission is hereby granted, without written agreement and without license or royalty
fees, to use, copy, modify, and distribute this software and its documentation for any
purpose, provided that the above copyright notice and the following two paragraphs appear
in all copies of this software.

IN NO EVENT SHALL THE COPYRIGHT HOLDER BE LIABLE TO ANY PARTY FOR DIRECT, INDIRECT,
SPECIAL, INCIDENTAL, OR CONSEQUENTIAL DAMAGES ARISING OUT OF THE USE OF THIS SOFTWARE AND
ITS DOCUMENTATION, EVEN IF THE COPYRIGHT HOLDER HAS BEEN ADVISED OF THE POSSIBILITY OF SUCH
DAMAGE.

THE COPYRIGHT HOLDER SPECIFICALLY DISCLAIMS ANY WARRANTIES, INCLUDING, BUT NOT LIMITED TO,
THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE. THE
SOFTWARE PROVIDED HEREUNDER IS ON AN "AS IS" BASIS, AND THE COPYRIGHT HOLDER HAS NO
OBLIGATION TO PROVIDE MAINTENANCE, SUPPORT, UPDATES, ENHANCEMENTS, OR MODIFICATIONS.

#### Unicode (ICU)

Copyright © 2016-2023 Unicode, Inc.

Permission is hereby granted, free of charge, to any person obtaining a copy of data files
and any associated documentation (the "Data Files") or software and any associated
documentation (the "Software") to deal in the Data Files or Software without restriction,
including without limitation the rights to use, copy, modify, merge, publish, distribute,
and/or sell copies of the Data Files or Software, and to permit persons to whom the Data
Files or Software are furnished to do so, provided that either (a) this copyright and
permission notice appear with all copies of the Data Files or Software, or (b) this
copyright and permission notice appear in associated Documentation.

THE DATA FILES AND SOFTWARE ARE PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A
PARTICULAR PURPOSE AND NONINFRINGEMENT OF THIRD PARTY RIGHTS.

IN NO EVENT SHALL THE COPYRIGHT HOLDER OR HOLDERS INCLUDED IN THIS NOTICE BE LIABLE FOR ANY
CLAIM, OR ANY SPECIAL INDIRECT OR CONSEQUENTIAL DAMAGES, OR ANY DAMAGES WHATSOEVER RESULTING
FROM LOSS OF USE, DATA OR PROFITS, WHETHER IN AN ACTION OF CONTRACT, NEGLIGENCE OR OTHER
TORTIOUS ACTION, ARISING OUT OF OR IN CONNECTION WITH THE USE OR PERFORMANCE OF THE DATA
FILES OR SOFTWARE.

Except as contained in this notice, the name of a copyright holder shall not be used in
advertising or otherwise to promote the sale, use or other dealings in these Data Files or
Software without prior written authorization of the copyright holder.

#### BSD-3-Clause (Skia, libwebp, libjpeg-turbo, Chromium's zlib parts)

Redistribution and use in source and binary forms, with or without modification, are
permitted provided that the following conditions are met: (1) Redistributions of source
code must retain the above copyright notice, this list of conditions and the following
disclaimer. (2) Redistributions in binary form must reproduce the above copyright notice,
this list of conditions and the following disclaimer in the documentation and/or other
materials provided with the distribution. (3) Neither the name of the copyright holder nor
the names of its contributors may be used to endorse or promote products derived from this
software without specific prior written permission.

THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND ANY EXPRESS
OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED WARRANTIES OF
MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE
COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL,
EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE
GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED
AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING
NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED
OF THE POSSIBILITY OF SUCH DAMAGE.

The Zlib and libpng-2.0 licences ask for no notice in a binary; their notices are above
regardless. The IJG licence asks for the sentence above about the Independent JPEG Group,
and the DNG SDK licence for the sentence about DNG technology.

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
