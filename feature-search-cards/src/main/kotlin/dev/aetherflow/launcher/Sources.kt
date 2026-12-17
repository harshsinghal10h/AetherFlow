@file:OptIn(
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package dev.aetherflow.launcher

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.DocumentsContract
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlin.math.*
import kotlinx.coroutines.*
import org.xmlpull.v1.XmlPullParser

data class FeedItem(val title: String, val url: String)

fun queryPhones(ctx: Context, q: String): List<Pair<String, String>> {
    if (
        q.length < 2 ||
            ctx.checkSelfPermission(android.Manifest.permission.READ_CONTACTS) !=
                PackageManager.PERMISSION_GRANTED
    )
        return emptyList()
    val rows = mutableListOf<Pair<String, String>>()
    val url = Uri.withAppendedPath(Phone.CONTENT_FILTER_URI, Uri.encode(q))
    ctx.contentResolver
        .query(url, arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER), null, null, null)
        ?.use { c ->
            while (rows.size < 5 && c.moveToNext()) {
                val number = c.getString(1) ?: continue
                val pair = (c.getString(0) ?: number) to number
                if (pair !in rows) rows.add(pair)
            }
        }
    return rows
}

@Composable
fun ContactMatches(query: String) {
    val ctx = LocalContext.current
    val h = LocalHub.current
    if (query.length < 2 || !h.prefs.yes("contacts") || h.focus) return
    var matches by remember(query) { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    LaunchedEffect(query) {
        delay(160)
        matches =
            withContext(Dispatchers.IO) {
                runCatching { queryPhones(ctx, query) }.getOrDefault(emptyList())
            }
    }
    if (matches.isNotEmpty()) {
        Section("Contacts")
        matches.forEach { (label, phone) ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Type(label, 17)
                    Type(phone, 13, LocalInk.current.muted)
                }
                Action("Dial") { h.action("dial:" + phone) }
                Spacer(Modifier.width(4.dp))
                Action("SMS") { h.action("sms:" + phone) }
            }
        }
    }
}

fun parseNews(xml: String): List<FeedItem> {
    val parser = android.util.Xml.newPullParser()
    parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
    parser.setInput(xml.reader())
    val list = mutableListOf<FeedItem>()
    var inItem = false
    var title = ""
    var link = ""
    var field = ""
    while (parser.eventType != XmlPullParser.END_DOCUMENT && list.size < 30) {
        when (parser.eventType) {
            XmlPullParser.START_TAG ->
                when (parser.name) {
                    "entry",
                    "item" -> {
                        inItem = true
                        title = ""
                        link = ""
                    }
                    "title" -> if (inItem) field = "title"
                    "link" ->
                        if (inItem) {
                            field = "link"
                            val href = parser.getAttributeValue(null, "href")
                            if (
                                href != null &&
                                    parser.getAttributeValue(null, "rel") in
                                        listOf(null, "alternate")
                            )
                                link = href
                        }
                }
            XmlPullParser.TEXT ->
                if (inItem)
                    when (field) {
                        "title" -> title = (title + parser.text).take(240)
                        "link" -> link = (link + parser.text).take(2048)
                    }
            XmlPullParser.END_TAG -> {
                if (parser.name == field) field = ""
                if (parser.name in listOf("item", "entry")) {
                    val uri = Uri.parse(link.trim())
                    if (
                        title.isNotBlank() &&
                            !uri.host.isNullOrBlank() &&
                            uri.scheme in listOf("https", "http")
                    )
                        list.add(FeedItem(title.trim(), uri.toString()))
                    inItem = false
                }
            }
        }
        parser.next()
    }
    return list.distinctBy { it.url }
}

fun news(url: String): List<FeedItem> {
    val src = URL(url)
    require(src.protocol == "https" && src.userInfo == null)
    val con = src.openConnection() as HttpsURLConnection
    con.connectTimeout = 7000
    con.readTimeout = 7000
    con.instanceFollowRedirects = false
    try {
        require(con.responseCode == 200)
        val content =
            con.inputStream.use { stream ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(8192)
                while (true) {
                    val n = stream.read(buf)
                    if (n < 0) break
                    require(out.size() + n <= 2097152)
                    out.write(buf, 0, n)
                }
                out.toString("UTF-8")
            }
        return parseNews(content)
    } finally {
        con.disconnect()
    }
}

@Composable
fun News() {
    val h = LocalHub.current
    val p = h.prefs
    val ctx = LocalContext.current
    var address by remember { mutableStateOf(p.str("feedUrl")) }
    var refresh by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf("") }
    var items by remember { mutableStateOf(emptyList<FeedItem>()) }
    LaunchedEffect(p.str("feedUrl"), refresh) {
        val url = p.str("feedUrl")
        items = emptyList()
        if (url.isBlank()) {
            message = ""
            return@LaunchedEffect
        }
        message = "Loading feed…"
        val result = withContext(Dispatchers.IO) { runCatching { news(url) } }
        items = result.getOrDefault(emptyList())
        message =
            when {
                result.isFailure -> "Could not load this feed. Check the HTTPS address."
                items.isEmpty() -> "No articles found."
                else -> ""
            }
    }
    Sheet("News") {
        Field(address, "HTTPS RSS or Atom address") { address = it }
        Type(
            "Opening this page contacts the feed provider. Use the direct feed URL.",
            14,
            LocalInk.current.muted,
            lines = 4,
        )
        Row {
            Action("Load feed") {
                if (Uri.parse(address.trim()).scheme == "https") {
                    p.set("feedUrl", address.trim())
                    refresh++
                } else h.message("Enter an HTTPS feed.")
            }
            Spacer(Modifier.width(6.dp))
            Action("Clear") {
                address = ""
                p.set("feedUrl", "")
            }
        }
        if (message.isNotBlank()) Type(message, 15, lines = 3)
        items.forEach { story ->
            Option(story.title, Uri.parse(story.url).host.orEmpty()) {
                runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(story.url))) }
                    .onFailure { h.message("No browser available.") }
            }
        }
    }
}

data class Document(val name: String, val uri: Uri, val type: String, val modified: Long)

fun recentFiles(context: Context, tree: Uri): List<Document> {
    val child =
        DocumentsContract.buildChildDocumentsUriUsingTree(
            tree,
            DocumentsContract.getTreeDocumentId(tree),
        )
    val cols =
        arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
    val docs = mutableListOf<Document>()
    context.contentResolver.query(child, cols, null, null, null)?.use { c ->
        while (c.moveToNext() && docs.size < 5000) {
            val type = c.getString(2) ?: continue
            if (type == DocumentsContract.Document.MIME_TYPE_DIR) continue
            docs.add(
                Document(
                    c.getString(1) ?: "File",
                    DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0)),
                    type,
                    c.getLong(3),
                )
            )
        }
    }
    return docs.sortedByDescending { it.modified }.take(5)
}

@Composable
fun RecentFiles() {
    val h = LocalHub.current
    val p = h.prefs
    val ctx = LocalContext.current
    if (h.focus) return
    listOf("Screenshots", "Downloads").forEach { label ->
        val tree = p.str("tree." + label)
        if (tree.isNotBlank()) {
            var items by remember(tree) { mutableStateOf<List<Document>>(emptyList()) }
            LaunchedEffect(tree) {
                items =
                    withContext(Dispatchers.IO) {
                        runCatching { recentFiles(ctx, Uri.parse(tree)) }.getOrDefault(emptyList())
                    }
            }
            Section(label)
            if (items.isEmpty()) Type("No recent files found.", 15)
            items.forEach { doc ->
                Option(doc.name) {
                    runCatching {
                            ctx.startActivity(
                                Intent(Intent.ACTION_VIEW)
                                    .setDataAndType(doc.uri, doc.type)
                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            )
                        }
                        .onFailure { h.message("No app can open this file.") }
                }
            }
        }
    }
}
