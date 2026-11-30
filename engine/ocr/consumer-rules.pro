# Consumer R8 rules of :engine:ocr (ticket M10-04, architecture §9).

# ML Kit: its component registrars are named in manifest meta-data and created by reflection, through their
# public constructor without parameters, when ML Kit starts. R8 removed those constructors, which left
# text recognition without its components in the minified build (found by MinifiedAppTest).
-keep class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }
