"""Makes the aligner of Tune Studio (https://huggingface.co/tuneperfect/tunestudio-aligner, CC BY-NC 4.0) small enough for a phone: 1262 -> 356 MB.
The weights of the matrices become whole numbers of 8 bits, nothing else changes, and so does the licence not.

python shrink.py aligner.onnx aligner-int8.onnx        needs onnx and onnxruntime
"""
import hashlib, os, sys
from onnxruntime.quantization import QuantType, quantize_dynamic

quantize_dynamic(sys.argv[1], sys.argv[2], op_types_to_quantize=["MatMul"], weight_type=QuantType.QInt8, per_channel=True, reduce_range=False, extra_options={"MatMulConstBOnly": True})
print(os.path.getsize(sys.argv[2]), hashlib.sha256(open(sys.argv[2], "rb").read()).hexdigest(), "for app/src/main/java/com/lormusic/app/data/LyricWords.kt")
