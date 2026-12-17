package dev.aetherflow.launcher

import android.app.job.*
import android.content.ComponentName
import android.content.Context
import android.util.AtomicFile
import java.io.File
import kotlinx.coroutines.*
import org.json.JSONObject

object Snapshots {
    private const val JOB = 1741

    private fun folder(ctx: Context) = File(ctx.noBackupFilesDir, "snapshots")

    private val valid = Regex("[0-9]{13}[.]json")

    @Synchronized
    fun list(ctx: Context) =
        folder(ctx)
            .listFiles()
            .orEmpty()
            .filter { it.isFile && valid.matches(it.name) }
            .map { it.name }
            .sortedDescending()

    @Synchronized
    fun save(ctx: Context, data: Map<String, String>, stamp: Long = System.currentTimeMillis()) {
        val dir = folder(ctx)
        require(dir.isDirectory || dir.mkdirs())
        val json =
            JSONObject()
                .put("schema", 1)
                .put(
                    "values",
                    JSONObject(
                        data.filterKeys { !it.startsWith("last.") && !it.startsWith("count.") }
                    ),
                )
                .toString()
        val file = AtomicFile(File(dir, "$stamp.json"))
        val out = file.startWrite()
        try {
            out.write(json.toByteArray())
            file.finishWrite(out)
        } catch (t: Throwable) {
            file.failWrite(out)
            throw t
        }
        list(ctx).drop(5).forEach { File(dir, it).delete() }
    }

    @Synchronized
    fun read(ctx: Context, name: String): Map<String, String> {
        require(name in list(ctx))
        return Layout {}
            .apply { restore(String(AtomicFile(File(folder(ctx), name)).readFully())) }
            .snapshot()
    }

    fun schedule(ctx: Context, enabled: Boolean): Boolean {
        val scheduler = ctx.getSystemService(JobScheduler::class.java)
        if (!enabled) {
            scheduler.cancel(JOB)
            return true
        }
        if (scheduler.getPendingJob(JOB) != null) return true
        return scheduler.schedule(
            JobInfo.Builder(JOB, ComponentName(ctx, SnapshotJob::class.java))
                .setPeriodic(86400000L)
                .setPersisted(true)
                .build()
        ) == JobScheduler.RESULT_SUCCESS
    }
}

class SnapshotJob : JobService() {
    private var job: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        job =
            CoroutineScope(Dispatchers.Main).launch {
                val completed =
                    withContext(Dispatchers.IO) {
                        runCatching {
                                val raw = JSONObject(File(filesDir, "layout.json").readText())
                                val values =
                                    raw.keys().asSequence().associateWith { raw.getString(it) }
                                if (values["dailyBackup"] == "true")
                                    Snapshots.save(this@SnapshotJob, values)
                            }
                            .isSuccess
                    }
                jobFinished(params, !completed)
            }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        job?.cancel()
        return true
    }
}
