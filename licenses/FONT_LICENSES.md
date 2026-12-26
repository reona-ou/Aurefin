# Bundled Font Licenses (第三方字体许可证声明)

Aurefin bundles the following font software to render Latin UI text (Google Sans) and Simplified Chinese / Traditional Chinese / Japanese text (Noto Sans SC / TC / JP).

All font binaries are **redistributed unmodified (Original Version)** — no subsetting, no glyph editing, no re-encoding, and no modification of internal font family names. Only the on-disk *file names* are simplified to remove URL-unsafe axis brackets; the internal primary font names and TTF binaries are untouched (SHA-256 verified against upstream).

## 1. Google Sans

- **Upstream source**: https://github.com/google/fonts/tree/main/ofl/googlesans (`GoogleSans[GRAD,opsz,wght].ttf`)
- **Copyright**: `Copyright 2025 The Google Sans Project Authors (https://github.com/googlefonts/googlesans)`
- **License**: SIL Open Font License, Version 1.1 (`licenses/fonts/OFL-GoogleSans.txt`, full text also shipped inside the app JAR at `fonts/LICENSE-GoogleSans-OFL.txt`)
- **Reserved Font Name**: None declared
- **Bundled file / SHA-256**:
  - `GoogleSans-Variable.ttf`
  - `d0a87d835a944b8b40d0e82a5651bb59ab97b936a2aeed5946eb57e7b2a3a90a`
- **Size**: 4,974,940 bytes

## 2. Noto Sans SC (Simplified Chinese)

- **Upstream source**: https://github.com/google/fonts/tree/main/ofl/notosanssc (`NotoSansSC[wght].ttf`)
- **Copyright**: `Copyright 2014-2021 Adobe (http://www.adobe.com/), with Reserved Font Name 'Source'`
- **License**: SIL Open Font License, Version 1.1 (`licenses/fonts/OFL-NotoSansSC.txt`, full text also shipped inside the app JAR at `fonts/LICENSE-NotoSansSC-OFL.txt`)
- **Reserved Font Name**: `'Source'` (primary font name is `Noto Sans SC`, not `Source`; binaries are unmodified Original Versions)
- **Bundled file / SHA-256**:
  - `NotoSansSC-Variable.ttf`
  - `a3041811a78c361b1de50f953c805e0244951c21c5bd412f7232ef0d899af0da`
- **Size**: 17,772,300 bytes

## 3. Noto Sans TC (Traditional Chinese)

- **Upstream source**: https://github.com/google/fonts/tree/main/ofl/notosanstc (`NotoSansTC[wght].ttf`)
- **Copyright**: `Copyright 2014-2021 Adobe (http://www.adobe.com/), with Reserved Font Name 'Source'`
- **License**: SIL Open Font License, Version 1.1 (`licenses/fonts/OFL-NotoSansTC.txt`, full text also shipped inside the app JAR at `fonts/LICENSE-NotoSansTC-OFL.txt`)
- **Reserved Font Name**: `'Source'`
- **Bundled file / SHA-256**:
  - `NotoSansTC-Variable.ttf`
  - `864727d210d54f2537bbe23b3a839436c3992af72de9322af5270897246bd44f`
- **Size**: 11,941,968 bytes

## 4. Noto Sans JP (Japanese)

- **Upstream source**: https://github.com/google/fonts/tree/main/ofl/notosansjp (`NotoSansJP[wght].ttf`)
- **Copyright**: `Copyright 2014-2021 Adobe (http://www.adobe.com/), with Reserved Font Name 'Source'`
- **License**: SIL Open Font License, Version 1.1 (`licenses/fonts/OFL-NotoSansJP.txt`, full text also shipped inside the app JAR at `fonts/LICENSE-NotoSansJP-OFL.txt`)
- **Reserved Font Name**: `'Source'`
- **Bundled file / SHA-256**:
  - `NotoSansJP-Variable.ttf`
  - `c2f3b4d463500a2ddcd3849cded1fceeb9fd6d1c32e6cbecd568453ba50fc68f`
- **Size**: 9,589,900 bytes

## OFL 1.1 Compliance Checklist

- [x] Fonts are not sold by themselves (bundled inside the Aurefin media client under OFL 1.1, permitted by Preamble and Condition 1).
- [x] Each bundled font copy is accompanied by its copyright notice and official OFL 1.1 text (`fonts/LICENSE-*-OFL.txt` inside the application resources and `licenses/fonts/*.txt` in source/binary distributions).
- [x] Original Versions distributed unmodified, so Reserved Font Names (`'Source'`) are used in original form as shipped; no Modified Version uses Reserved Font Names.
- [x] Copyright holder / Author names are never used to endorse or advertise the application (only attribution acknowledgements).
- [x] Font binaries remain distributed solely under SIL OFL 1.1 (they are independent font files, not relicensed under Aurefin's application license).
- [x] Runtime attribution and full license text are viewable in-app via **Settings (设置) → About (关于) → 开源字体与许可**.
