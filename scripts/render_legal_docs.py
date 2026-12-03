#!/usr/bin/env python3
"""Render legal/*.md into self-contained, hostable HTML, and copy the source
Markdown into the app module's assets so it can also be rendered in-app.

Play Store/App Store require the privacy policy (and any other legal pages
linked from the listing) to live at a real URL, not just ship inside the
APK - the HTML output is what you'd upload to GitHub Pages or similar. The
in-app screens (see shared/src/androidMain/kotlin/info/piepgras/mandelbrotviewer/legal/) read
the copied Markdown directly from assets at runtime.

legal/*.md is the file to hand-edit; legal/*.html and the copies under
shared/src/androidMain/composeResources/files/legal/ are generated - re-run this script after any change:

    python3 scripts/render_legal_docs.py
"""
import html
import re
import shutil
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parent.parent
LEGAL_DIR = REPO_ROOT / "legal"
ASSETS_DIR = REPO_ROOT / "shared/src/androidMain/composeResources/files/legal"
APP_NAME = "Mandelbrot Viewer"

# The in-app Licence document is not written by hand and not kept in legal/: it is
# the repository's own LICENSE and THIRD-PARTY-NOTICES.md, which are what the
# published source carries, so that every installed copy carries them too - the
# MIT License's one condition. Its hosted home is the source repository, so it
# gets no HTML here.
LICENSE_FILE = REPO_ROOT / "LICENSE"
NOTICES_FILE = REPO_ROOT / "THIRD-PARTY-NOTICES.md"
LICENSE_ASSET = ASSETS_DIR / "license.md"

# The App Store set: legal/ios/*.md, rendered to HTML beside it (hosted under
# /legal/mandelbrot-viewer/app-store/) and copied into the iPhone build's own resources -
# and only there: each build ships its own store's documents, never the other's.
IOS_LEGAL_DIR = LEGAL_DIR / "ios"
IOS_ASSETS_DIR = REPO_ROOT / "shared/src/iosMain/composeResources/files/legal"
IOS_LICENSE_ASSET = IOS_ASSETS_DIR / "license.md"

# What the iPhone build ships, which is not what the Android build ships: the notices'
# own "Shipped in the app" table names the Android libraries. The rest of
# THIRD-PARTY-NOTICES.md from "## Photographs" on is true of both builds and is reused.
IOS_SHIPPED = """## Shipped in the app

| Component | Licence |
| --- | --- |
| Kotlin standard library, `kotlinx.coroutines`, `kotlinx.serialization` (JetBrains) | Apache-2.0 |
| Compose Multiplatform `runtime`, `foundation`, `ui`, `material3`, `components-resources`, `material-icons-extended`, `lifecycle` (JetBrains) | Apache-2.0 |
| Skiko (JetBrains) | Apache-2.0 |
| Skia, the graphics library Skiko is built on: Copyright (c) 2011 Google Inc. All rights reserved. | BSD-3-Clause |

**Apache-2.0 components combine freely with an MIT project.** Each keeps its own
notice. The licence text is at https://www.apache.org/licenses/LICENSE-2.0.

## Inside Skia and Skiko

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

### HarfBuzz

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

### Unicode (ICU)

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

### BSD-3-Clause (Skia, libwebp, libjpeg-turbo, Chromium's zlib parts)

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
"""

HTML_TEMPLATE = """<!doctype html>
<html lang="{lang}">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>{title} - Mandelbrot Viewer</title>
<style>
  body {{ font-family: -apple-system, Segoe UI, Roboto, sans-serif; max-width: 40rem;
         margin: 2rem auto; padding: 0 1rem; line-height: 1.5; color: #1a1a1a; }}
  h1 {{ font-size: 1.6rem; }}
  h2 {{ font-size: 1.15rem; margin-top: 2rem; }}
  h3 {{ font-size: 1rem; margin-top: 1.4rem; }}
  ul {{ padding-left: 1.3rem; }}
  code {{ background: #f5f5f5; padding: 0.1rem 0.3rem; border-radius: 3px; font-size: 0.9em; }}
  @media (prefers-color-scheme: dark) {{
    body {{ background: #16181c; color: #e6e6e6; }}
    code {{ background: #22252b; }}
    a {{ color: #7fb0ff; }}
  }}
</style>
</head>
<body>
{body}
</body>
</html>
"""


def inline(text: str) -> str:
    """Inline Markdown: code, links, bold, italics. Everything else is escaped."""
    out = html.escape(text)
    out = re.sub(r"`([^`]+)`", r"<code>\1</code>", out)
    out = re.sub(r"\[([^\]]+)\]\(([^)]+)\)", _link, out)
    out = re.sub(r"\*\*([^*]+)\*\*", r"<strong>\1</strong>", out)
    out = re.sub(r"(?<!\*)\*([^*\n]+)\*(?!\*)", r"<em>\1</em>", out)
    out = re.sub(r"(?<![\"'>=])\bhttps?://[^\s<>\"]+", _bare_url, out)
    out = re.sub(r"(?<![\">:/])\b([\w.+-]+@[\w-]+\.[\w.]+)\b",
                 r'<a href="mailto:\1">\1</a>', out)
    return out


def _link(match: re.Match) -> str:
    label, target = match.group(1), match.group(2)
    if target.endswith(".md"):
        target = Path(target).stem + ".html"
    external = ' target="_blank" rel="noopener"' if target.startswith("http") else ""
    return f'<a href="{target}"{external}>{label}</a>'


def _bare_url(match: re.Match) -> str:
    url = match.group(0).rstrip(".,;:)")
    trailing = match.group(0)[len(url):]
    return f'<a href="{url}" target="_blank" rel="noopener">{url}</a>{trailing}'


def markdown_to_html(text: str) -> str:
    """Convert Markdown to HTML. Handles headings, paragraphs, lists, and
    inline formatting."""
    lines = text.splitlines()
    out: list[str] = []
    i = 0
    open_list: str | None = None

    def close_list() -> None:
        nonlocal open_list
        if open_list:
            out.append(f"</{open_list}>")
            open_list = None

    while i < len(lines):
        line = lines[i]
        stripped = line.strip()

        if not stripped:
            close_list()
            i += 1
            continue

        heading = re.match(r"^(#{1,4})\s+(.*)$", stripped)
        if heading:
            close_list()
            level = len(heading.group(1))
            tag = f"h{level}"
            out.append(f"<{tag}>{inline(heading.group(2))}</{tag}>")
            i += 1
            continue

        bullet = re.match(r"^\s*([-*]|\d+\.)\s+(.*)$", line)
        if bullet:
            kind = "ul" if bullet.group(1) in ("-", "*") else "ol"
            if open_list != kind:
                close_list()
                out.append(f"<{kind}>")
                open_list = kind
            item = [bullet.group(2)]
            i += 1
            while i < len(lines) and lines[i].startswith(("  ", "\t")) and lines[i].strip():
                item.append(lines[i].strip())
                i += 1
            out.append(f"<li>{inline(' '.join(item))}</li>")
            continue

        close_list()
        para = [stripped]
        i += 1
        while i < len(lines) and lines[i].strip() and not re.match(
                r"^\s*([-*>|#]|\d+\.)\s", lines[i]):
            para.append(lines[i].strip())
            i += 1
        out.append(f"<p>{inline(' '.join(para))}</p>")

    close_list()
    return "\n".join(out)


def licence_document() -> str:
    """LICENSE as a document the in-app reader can show, followed by the notices.

    The licence's first line is its title. The notices' headings move down a
    level to sit under it. Their links are reduced to their labels: relative
    paths mean nothing inside the app, and an http link would be one more place
    the app hands an address to the browser, which the privacy policy and the
    permissions document enumerate - this document is not one of them.
    """
    title, _, body = LICENSE_FILE.read_text().strip().partition("\n")
    notices = NOTICES_FILE.read_text().strip()
    notices = re.sub(r"^(#+)", r"#\1", notices, flags=re.M)
    notices = re.sub(r"\[([^\]]+)\]\([^)]+\)", r"\1", notices)
    return f"# {title.strip()}\n\n{body.strip()}\n\n{notices}\n"


def ios_licence_document() -> str:
    """The iPhone build's Licence document: LICENSE, its own shipped table, and the
    photographs and everything else from THIRD-PARTY-NOTICES.md."""
    title, _, body = LICENSE_FILE.read_text().strip().partition("\n")
    notices = NOTICES_FILE.read_text().strip()
    rest = notices[notices.index("## Photographs"):]
    intro = ("# Third-party notices\n\nMandelbrot Viewer is licensed under the MIT License. "
             "It builds on the libraries below, each under its own licence, and it ships nine "
             "photographs that are not its own.\n\n")
    text = intro + IOS_SHIPPED + "\n" + rest
    text = re.sub(r"^(#+)", r"#\1", text, flags=re.M)
    text = re.sub(r"\[([^\]]+)\]\([^)]+\)", r"\1", text)
    return f"# {title.strip()}\n\n{body.strip()}\n\n{text}\n"


def render(md_path: Path, assets_dir: Path) -> None:
    lang = "de" if md_path.name.endswith(".de.md") else "en"
    text = md_path.read_text()
    title_match = re.search(r"^#\s+(.*)$", text, re.M)
    title = title_match.group(1).strip() if title_match else md_path.stem
    html_out = HTML_TEMPLATE.format(title=html.escape(title), body=markdown_to_html(text), lang=lang)
    out_path = md_path.with_suffix(".html")
    out_path.write_text(html_out)
    print(f"Wrote {out_path}")
    asset_path = assets_dir / md_path.name
    shutil.copyfile(md_path, asset_path)
    print(f"Copied to {asset_path}")


def main() -> None:
    md_files = sorted(LEGAL_DIR.glob("*.md"))
    if not md_files:
        raise SystemExit(f"No .md files found under {LEGAL_DIR}")

    ASSETS_DIR.mkdir(parents=True, exist_ok=True)
    for md_path in md_files:
        lang = "de" if md_path.name.endswith(".de.md") else "en"
        text = md_path.read_text()
        title_match = re.search(r"^#\s+(.*)$", text, re.M)
        title = title_match.group(1).strip() if title_match else md_path.stem
        body = markdown_to_html(text)
        html_out = HTML_TEMPLATE.format(
            title=html.escape(title),
            body=body,
            lang=lang,
        )
        out_path = md_path.with_suffix(".html")
        out_path.write_text(html_out)
        print(f"Wrote {out_path}")

        asset_path = ASSETS_DIR / md_path.name
        shutil.copyfile(md_path, asset_path)
        print(f"Copied to {asset_path}")

    LICENSE_ASSET.write_text(licence_document())
    print(f"Wrote {LICENSE_ASSET}")

    ios_files = sorted(IOS_LEGAL_DIR.glob("*.md"))
    if ios_files:
        IOS_ASSETS_DIR.mkdir(parents=True, exist_ok=True)
        for md_path in ios_files:
            render(md_path, IOS_ASSETS_DIR)
        IOS_LICENSE_ASSET.write_text(ios_licence_document())
        print(f"Wrote {IOS_LICENSE_ASSET}")


if __name__ == "__main__":
    main()
