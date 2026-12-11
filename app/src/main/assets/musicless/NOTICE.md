# On-device music separation

The vocals and accompaniment ONNX models are Spleeter 2-stem exports distributed
by [newtube-musicless](https://github.com/yshalsager/newtube-musicless) under MIT.
They are fetched on first use from the `musicless-models-v1` release and checked
against the SHA-256 digests in `MusiclessModels.java` before loading.

The separation DSP is adapted from the MIT-licensed implementation by
الكتب المُيسّرة and the Sawn integration. License texts for the DSP lineage,
model weights, and model distribution are included alongside this notice.
ONNX Runtime Android is provided by Microsoft under MIT.

The compressed voice and accompaniment model files total about 36 MB. Audio
separation runs locally on the device; model download is the only network
operation specific to this feature.
