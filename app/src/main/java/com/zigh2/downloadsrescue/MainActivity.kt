package com.zigh2.downloadsrescue

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        RescueHub.ensureLoaded(applicationContext)
        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Surface(modifier = Modifier.fillMaxSize()) { RescueScreen() }
                }
            }
        }
    }
}

private fun hasAllFiles(ctx: Context): Boolean =
    if (Build.VERSION.SDK_INT >= 30) {
        Environment.isExternalStorageManager()
    } else {
        ctx.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    }

private fun toast(ctx: Context, msg: String) {
    Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
}

private fun startSettings(ctx: Context, intent: Intent) {
    try {
        ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
        toast(ctx, "تعذّر فتح الإعدادات")
    }
}

/** صفوف التصدير: كل روابط اللقطة، ثم ما لم يُستعد وليس له رابط. */
private fun buildExportRows(ctx: Context, items: List<Item>): List<ExportRow> {
    val links = try {
        LinkBook.sync(ctx)
    } catch (e: Exception) {
        RescueHub.state.value.links
    }
    val rows = ArrayList<ExportRow>()
    val names = HashSet<String>()
    for (l in links) {
        rows.add(ExportRow(l.name, l.status.label, l.url, l.owner, l.path, l.size))
        names.add(l.name)
    }
    for (i in items) {
        val unresolved = i.status == ItemStatus.MISSING || i.status == ItemStatus.FAILED ||
            i.status == ItemStatus.UNREACHABLE || i.status == ItemStatus.INFLIGHT
        if (unresolved && !NameMatcher.existsIn(i.title, names)) {
            rows.add(ExportRow(i.title, i.status.label, "", "", "", 0L))
        }
    }
    return rows
}

@Composable
private fun PermRow(title: String, ok: Boolean, action: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text((if (ok) "✓ " else "✗ ") + title, style = MaterialTheme.typography.bodyMedium)
        if (!ok) TextButton(onClick = onClick) { Text(action) }
    }
}

@Composable
private fun RescueScreen() {
    val ctx = LocalContext.current
    val s by RescueHub.state.collectAsStateWithLifecycle()
    var tick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }

    val filesOk = remember(tick) { hasAllFiles(ctx) }
    val battOk = remember(tick) {
        ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName)
    }
    val notifOk = remember(tick) {
        Build.VERSION.SDK_INT < 33 ||
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }
    val scope = rememberCoroutineScope()

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val msg = withContext(Dispatchers.IO) {
                    try {
                        val text = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
                        val entries = LinkLogic.parseImport(text)
                        var added = 0
                        RescueHub.update { st ->
                            val r = LinkLogic.addImported(st.links, entries)
                            added = r.second
                            st.copy(links = r.first)
                        }
                        LinkBook.save(ctx, RescueHub.state.value.links)
                        "استُوردت $added رابطاً جديداً من ${entries.size}"
                    } catch (e: Exception) {
                        "تعذّر الاستيراد: " + e.message
                    }
                }
                RescueHub.log(msg)
                toast(ctx, msg)
            }
        }
    }

    fun ready(): RescueAccessibilityService? {
        val svc = RescueHub.service
        if (svc == null) {
            toast(ctx, "فعّل خدمة إمكانية الوصول أولاً")
            return null
        }
        if (!filesOk) {
            toast(ctx, "امنح صلاحية الوصول لكل الملفات أولاً")
            return null
        }
        return svc
    }

    val total = s.items.size
    val cExists = s.items.count { it.status == ItemStatus.EXISTS }
    val cMissing = s.items.count { it.status == ItemStatus.MISSING }
    val cInflight = s.items.count { it.status == ItemStatus.INFLIGHT }
    val cRestored = s.items.count { it.status == ItemStatus.RESTORED }
    val cFailed = s.items.count { it.status == ItemStatus.FAILED }
    val cUnreach = s.items.count { it.status == ItemStatus.UNREACHABLE }
    val lPresent = s.links.count { it.status == LinkStatus.PRESENT }
    val lNeeded = s.links.count { it.status == LinkStatus.NEEDED }
    val lRunning = s.links.count { it.status == LinkStatus.DOWNLOADING }
    val lDone = s.links.count { it.status == LinkStatus.DONE }
    val lFailed = s.links.count { it.status == LinkStatus.FAILED }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("استعادة التنزيلات", style = MaterialTheme.typography.headlineMedium)

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("الصلاحيات", style = MaterialTheme.typography.titleMedium)
                PermRow("خدمة إمكانية الوصول", s.serviceConnected, "تفعيل") {
                    startSettings(ctx, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                }
                PermRow("الوصول لكل الملفات", filesOk, "منح") {
                    val pkg = Uri.parse("package:" + ctx.packageName)
                    startSettings(ctx, Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, pkg))
                }
                PermRow("الإشعارات", notifOk, "منح") {
                    if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                PermRow("استثناء توفير البطارية", battOk, "منح") {
                    val pkg = Uri.parse("package:" + ctx.packageName)
                    startSettings(ctx, Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkg))
                }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("الحالة: " + s.phase, style = MaterialTheme.typography.titleMedium)
                Text("في قائمة Downloaded: $total   |   ملفات موجودة في الذاكرة: ${s.existingCount}")
                Text("موجود: $cExists   محذوف: $cMissing   جارٍ: $cInflight")
                Text("مستعاد: $cRestored   فشل: $cFailed   لم يظهر: $cUnreach")
                Text("روابط متاحة للتصدير الآن: ${s.records}")
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("عدد الملفات المنزَّلة في الوقت نفسه: ${s.concurrency}", style = MaterialTheme.typography.titleMedium)
                Slider(
                    value = s.concurrency.toFloat(),
                    onValueChange = { RescueHub.setConcurrency(ctx, it.roundToInt()) },
                    valueRange = Const.MIN_CONCURRENCY.toFloat()..Const.MAX_CONCURRENCY.toFloat(),
                    steps = Const.MAX_CONCURRENCY - Const.MIN_CONCURRENCY - 1
                )
                Text("الافتراضي ${Const.DEFAULT_CONCURRENCY}. يسري التغيير فوراً حتى أثناء العمل.", style = MaterialTheme.typography.bodySmall)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("وضع الدفعات", style = MaterialTheme.typography.titleSmall)
                    Switch(checked = s.batchMode, onCheckedChange = { RescueHub.setBatchMode(ctx, it) })
                }
                Text(
                    if (s.batchMode) {
                        "مفعّل: تبدأ دفعة من ${s.concurrency} ملفات، ولا تبدأ الدفعة التالية إلا بعد انتهاء كل ملفات الدفعة الحالية."
                    } else {
                        "معطّل: كلما انتهى ملف يبدأ ملف جديد مكانه، فيبقى العدد الجاري ثابتاً."
                    },
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("اللقطة والمحمّل الداخلي", style = MaterialTheme.typography.titleMedium)
                Text("روابط محفوظة: ${s.links.size}   موجود: $lPresent   مفقود: $lNeeded")
                Text("جارٍ: $lRunning   مكتمل: $lDone   فشل: $lFailed")
                s.active.forEach { a ->
                    Text(a.name, style = MaterialTheme.typography.bodySmall)
                    if (a.total > 0) {
                        LinearProgressIndicator(
                            progress = { (a.done.toFloat() / a.total.toFloat()).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        if (!filesOk) {
                            toast(ctx, "امنح صلاحية الوصول لكل الملفات أولاً")
                        } else {
                            scope.launch {
                                val n = withContext(Dispatchers.IO) {
                                    try {
                                        LinkBook.sync(ctx).size
                                    } catch (e: Exception) {
                                        -1
                                    }
                                }
                                RescueHub.log(if (n >= 0) "اللقطة: $n رابطاً محفوظاً" else "تعذّر تحديث اللقطة")
                            }
                        }
                    }) { Text("تحديث اللقطة") }
                    Button(
                        onClick = {
                            if (!filesOk) toast(ctx, "امنح صلاحية الوصول لكل الملفات أولاً") else DownloadService.start(ctx)
                        },
                        enabled = !s.dlRunning && lNeeded > 0
                    ) { Text("تنزيل المفقود") }
                    OutlinedButton(onClick = { DownloadService.stop(ctx) }, enabled = s.dlRunning) { Text("إيقاف") }
                }
                OutlinedButton(onClick = { importLauncher.launch(arrayOf("*/*")) }) { Text("استيراد روابط من ملف") }
                Text(
                    "يعمل التنزيل الداخلي في الخلفية بإشعار، ولا يحتاج إبقاء أي شاشة ظاهرة. " +
                        "استعمل «تحديث اللقطة» بعد كل فحص لحفظ روابط الملفات الموجودة.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { ready()?.let { UiDriver.launchDownloads(ctx); it.scan() } },
                enabled = !s.running
            ) { Text("فحص") }
            Button(
                onClick = { ready()?.let { UiDriver.launchDownloads(ctx); it.restore() } },
                enabled = !s.running
            ) { Text("ابدأ الاستعادة") }
            OutlinedButton(
                onClick = { RescueHub.service?.pause() },
                enabled = s.running
            ) { Text("إيقاف") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                scope.launch {
                    val msg = withContext(Dispatchers.IO) {
                        try {
                            val rows = buildExportRows(ctx, RescueHub.state.value.items)
                            "حُفظ في: " + ExportWriter.writeAll(ctx, rows)
                        } catch (e: Exception) {
                            "تعذّر التصدير: " + e.message
                        }
                    }
                    RescueHub.update { it.copy(lastExport = msg) }
                    RescueHub.log(msg)
                }
            }) { Text("تصدير الروابط") }
            OutlinedButton(onClick = { UiDriver.launchDownloads(ctx) }) { Text("فتح Downloads") }
            OutlinedButton(
                onClick = { RescueHub.service?.let { UiDriver.launchDownloads(ctx); it.diagnose() } ?: toast(ctx, "فعّل الخدمة أولاً") },
                enabled = !s.running
            ) { Text("تشخيص") }
        }
        if (s.lastExport.isNotEmpty()) Text(s.lastExport, style = MaterialTheme.typography.bodySmall)

        Text(
            "تنبيه: أثناء الاستعادة تبقى شاشة Downloads في الواجهة والشاشة مضاءة. " +
                "إن فتحت هذا التطبيق تنتظر الأتمتة ولا تسحبك؛ عُد إلى Downloads لتستأنف.",
            style = MaterialTheme.typography.bodySmall
        )

        val attention = s.items.filter { it.status == ItemStatus.FAILED || it.status == ItemStatus.UNREACHABLE }
        if (attention.isNotEmpty()) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("تحتاج انتباهاً (${attention.size})", style = MaterialTheme.typography.titleMedium)
                    attention.take(20).forEach { Text("${it.status.label}: ${it.title}", style = MaterialTheme.typography.bodySmall) }
                }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("السجل", style = MaterialTheme.typography.titleMedium)
                s.log.take(40).forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
}
