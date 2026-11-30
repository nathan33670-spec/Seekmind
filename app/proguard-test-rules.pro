# R8 rules of the instrumented test APK, when it tests the minified `benchmark` build (ticket M10-04).
# The test APK is processed only so that it calls the application under its shrunk and renamed names;
# the test code itself ships nowhere, so it is kept as written.
-dontshrink
-dontoptimize
-dontobfuscate

# Material, brought by the accessibility checks of Compose tests, refers to AppCompat, which the tests
# never load.
-dontwarn androidx.appcompat.graphics.drawable.DrawableWrapper
# Error Prone annotations, compile-time only, refer to the annotation-processing API.
-dontwarn javax.lang.model.element.Modifier
