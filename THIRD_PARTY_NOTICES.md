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

## On-device music separation

YouTube playback can use an on-device Spleeter 2-stem ONNX model to separate vocals
from accompaniment. The compressed model files are downloaded on first use from
[yuliskov/newtube-musicless](https://github.com/yshalsager/newtube-musicless/releases/tag/musicless-models-v1)
and SHA-256 verified before loading. Model weights are licensed by Deezer under MIT;
the model distribution and DSP lineage notices are in
`app/src/main/assets/musicless/`.

The DSP approach is based on the MIT-licensed implementation by الكتب المُيسّرة
([ieasybooks/musicless](https://github.com/ieasybooks/musicless)); the model bundle is
also distributed under MIT by yuliskov. ONNX Runtime Android 1.32.0 is distributed
under MIT by Microsoft. This app's integration code remains GPL-3.0-or-later.
