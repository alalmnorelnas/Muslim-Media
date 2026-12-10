# Third-party notices

## NewPipe Extractor

This application uses NewPipe Extractor `v0.24.8` from
[TeamNewPipe/NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor) through its
JitPack Maven artifact. NewPipe Extractor is licensed under GNU GPL version 3 or later.
The YouTube search and stream-extraction adapter in `app/src/main/java/.../youtube` calls the
library; the upstream library sources are not modified or copied into this repository.

The GNU GPL license text is included in `app/src/main/assets/licenses/GPL-3.0.txt` and at the
repository root. NewPipe Extractor is part of the extraction foundation used by Sawn; this initial
migration stage provides in-app YouTube search and playback, while later stages can replace the
legacy WebView experience with additional Sawn UI and features.

Upstream project: https://github.com/TeamNewPipe/NewPipeExtractor
License: https://www.gnu.org/licenses/gpl-3.0.html
