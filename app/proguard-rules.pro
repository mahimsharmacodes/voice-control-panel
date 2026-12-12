# Handlers are referenced directly from FeatureRegistry, so R8 keeps them.
# Keep service/receiver classes named in the manifest (AGP does this automatically).
-keepattributes SourceFile,LineNumberTable
