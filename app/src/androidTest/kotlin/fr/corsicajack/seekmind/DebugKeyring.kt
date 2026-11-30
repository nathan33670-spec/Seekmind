package fr.corsicajack.seekmind

/**
 * A test that activates a code of the test key `l-test`, which only the debug build trusts
 * (docs/specs/monetisation.md, ticket M8-05). A release build rightly refuses it, so the test is left
 * out of the run on the minified build (ticket M10-04) and runs on the debug build only.
 */
@Retention(AnnotationRetention.RUNTIME)
@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION)
annotation class DebugKeyring
