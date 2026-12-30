# Keep Kotlin serialization and Jetpack Compose classes safe if minify is enabled later
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
