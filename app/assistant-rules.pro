# LiteRT-LM 0.20.1 looks up Kotlin accessors (including SamplerConfig.getTopK)
# and streaming callbacks from native code. Its AAR ships no consumer rules.
-keep class com.google.ai.edge.litertlm.** { *; }
