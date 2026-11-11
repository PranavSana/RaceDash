package com.sana.racedash.legal

import android.content.Context
import androidx.compose.runtime.staticCompositionLocalOf
import org.json.JSONObject

val LocalRDLegal = staticCompositionLocalOf<(String) -> Unit> { {} }

data class LegalDocument(val route: String, val title: String, val file: String)

object LegalDocuments {
    val documents = listOf(
        LegalDocument("privacy", "Privacy Policy", "privacy.md"),
        LegalDocument("terms", "Terms of Use", "terms.md"),
        LegalDocument("community", "Community Guidelines", "community-guidelines.md"),
        LegalDocument("notices", "Legal & third-party notices", "legal-notices.md"),
        LegalDocument("licenses", "Open-source licences", "open-source-licences.md"),
        LegalDocument("account-data", "Account & data", "account-deletion.md")
    )
    fun config(context: Context): JSONObject = context.assets.open("legal/config.json").bufferedReader().use { JSONObject(it.readText()) }
    fun content(context: Context, document: LegalDocument): String {
        var source = context.assets.open("legal/${document.file}").bufferedReader().use { it.readText() }
        val config = config(context)
        source = source.replace("{{EFFECTIVE_DATE}}", config.getString("effectiveDate"))
        config.keys().forEach { key -> if (key.startsWith("[")) source = source.replace(key, config.getString(key)) }
        if (document.route == "notices") {
            source += "\n\n## Widget artwork credits\n\n" +
                listOf("widget_portrait_attributions.txt", "widget_team_logos_source.txt").joinToString("\n\n") { file ->
                    context.assets.open(file).bufferedReader().use { it.readText() }
                }
        }
        return source
    }
}
