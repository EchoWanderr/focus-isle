# Keep kotlinx.serialization generated serializers for release builds that enable shrinking.
-keepattributes *Annotation*, InnerClasses
-dontwarn kotlinx.serialization.**
