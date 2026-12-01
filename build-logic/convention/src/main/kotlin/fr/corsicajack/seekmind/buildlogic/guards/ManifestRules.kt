package fr.corsicajack.seekmind.buildlogic.guards

import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element

private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"

/**
 * Rules applied to a merged release manifest (INV-01, INV-09, INV-12) and to the accessibility
 * service configuration (INV-02). Pure functions: tested without Gradle.
 */
object ManifestRules {
    private val componentTags = listOf("activity", "activity-alias", "service", "receiver", "provider")
    private const val DISABLED = "enabled=false"
    private const val STARTUP_PROVIDER = "androidx.startup.InitializationProvider"
    private val allowedCapabilities = setOf("canRetrieveWindowContent", "canTakeScreenshot")

    /**
     * @param allowedPermissions permission names; `${applicationId}` is replaced by [applicationId].
     * @param exportedAllowlist entries `component.Name`, then optionally `required.Permission`, then
     *   optionally `enabled=false` (the component must then be declared disabled).
     * @param removedComponents names of library components that must not be in the manifest at all,
     *   exported or not (library telemetry, INV-08).
     */
    fun checkManifest(
        manifestXml: String,
        applicationId: String,
        allowedPermissions: List<String>,
        exportedAllowlist: List<String>,
        removedComponents: List<String> = emptyList(),
    ): List<String> {
        val root = parse(manifestXml)
        val violations = mutableListOf<String>()

        val allowed = allowedPermissions.map { it.replace("\${applicationId}", applicationId) }.toSet()
        listOf("uses-permission", "uses-permission-sdk-23").forEach { tag ->
            root.elements(tag).map { it.android("name") }.forEach { permission ->
                if (permission !in allowed) violations += "Permission not allowed: $permission"
            }
        }

        val entries = exportedAllowlist.map { it.split(Regex("\\s+")) }
        val exported = entries.associate { parts -> parts[0] to parts.drop(1).firstOrNull { it != DISABLED } }
        val disabled = entries.filter { DISABLED in it.drop(1) }.map { it[0] }.toSet()
        val removed = removedComponents.toSet()
        componentTags.forEach { tag ->
            root.elements(tag).forEach { component ->
                val name = component.android("name")
                if (name in removed) violations += "Component must be removed: $tag $name"
                // A library may also start itself through androidx.startup: its initializer is a <meta-data>
                // of the InitializationProvider, not a component of its own.
                if (name == STARTUP_PROVIDER) {
                    component.elements("meta-data").map { it.android("name") }.filter { it in removed }.forEach {
                        violations += "Initializer must be removed: $it (androidx.startup)"
                    }
                }
                val exportedAttr = component.android("exported")
                val hasFilter = component.getElementsByTagName("intent-filter").length > 0
                val isExported = exportedAttr == "true" || (exportedAttr.isEmpty() && hasFilter)
                if (!isExported) return@forEach
                when {
                    name !in exported -> violations += "Exported component not allowed: $tag $name"

                    exported[name] != null && component.android("permission") != exported[name] ->
                        violations += "Exported component $name must require permission ${exported[name]}"

                    name in disabled && component.android("enabled") != "false" ->
                        violations += "Exported component $name must be declared disabled (android:enabled=\"false\")"
                }
            }
        }

        val application = root.elements("application").firstOrNull()
        if (application?.android("allowBackup") != "false") {
            violations += "application must declare android:allowBackup=\"false\""
        }
        // Android 12+: allowBackup="false" alone still lets a device-to-device transfer copy the files.
        if (application?.android("dataExtractionRules").isNullOrEmpty()) {
            violations += "application must declare android:dataExtractionRules (INV-09)"
        }
        return violations
    }

    /** INV-02: only the two read capabilities, and never the accessibility-tool flag (D-10). */
    fun checkAccessibilityConfig(path: String, configXml: String): List<String> {
        val root = parse(configXml)
        val violations = mutableListOf<String>()
        val attributes = root.attributes
        for (i in 0 until attributes.length) {
            val attribute = attributes.item(i)
            if (attribute.namespaceURI != ANDROID_NS) continue
            val name = attribute.localName
            when {
                name == "isAccessibilityTool" && attribute.nodeValue == "true" ->
                    violations += "$path: isAccessibilityTool must not be declared (decision D-10)"

                name.startsWith("can") && attribute.nodeValue == "true" && name !in allowedCapabilities ->
                    violations += "$path: capability not allowed: $name"
            }
        }
        return violations
    }

    private fun parse(xml: String): Element {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        }
        return factory.newDocumentBuilder().parse(xml.byteInputStream()).documentElement
    }

    private fun Element.elements(tag: String): List<Element> {
        val nodes = getElementsByTagName(tag)
        return (0 until nodes.length).map { nodes.item(it) as Element }
    }

    private fun Element.android(attribute: String): String = getAttributeNS(ANDROID_NS, attribute)
}
