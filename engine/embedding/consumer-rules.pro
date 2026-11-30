# Consumer R8 rules of :engine:embedding (ticket M10-04, architecture §9).

# ONNX Runtime: its native code finds by name, through JNI, the Java classes it creates (tensors,
# results, exceptions, node information) and the members it reads or calls. Its own consumer rules keep
# only some of them, so a shrunk or renamed one fails at the first inference.
-keep class ai.onnxruntime.** { *; }
