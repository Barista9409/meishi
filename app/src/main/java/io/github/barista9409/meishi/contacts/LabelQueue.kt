package io.github.barista9409.meishi.contacts

import android.accounts.Account
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.os.Bundle
import android.provider.ContactsContract
import android.provider.ContactsContract.Groups
import androidx.work.BackoffPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import org.json.JSONArray
import java.util.concurrent.TimeUnit

/**
 * まだ付けていないラベル（raw → ラベル名）。
 *
 * Google のアカウントで、Google にまだ届いていない新しいラベル（グループに SOURCE_ID がない）へ人を入れると、
 * Google の同期がその人たちを端末から消してしまう（「店舗」「友人」「錦丘中」「年賀状」で実際に起きた。2026-12-13）。
 * そこで、新しいラベルはまず空のまま作って Google に届くのを待ち、届いてから（SOURCE_ID が付いてから）人を入れる。
 * 待っているあいだも、一覧・詳細・GitHub との同期では付いているものとして扱う
 */
class LabelQueue(private val context: Context) {
    private val prefs = context.getSharedPreferences("label_queue", Context.MODE_PRIVATE)

    fun all(): List<Pair<Long, String>> = runCatching {
        val a = JSONArray(prefs.getString(KEY, "[]"))
        (0 until a.length()).map { a.getJSONArray(it).let { p -> p.getLong(0) to p.getString(1) } }
    }.getOrDefault(emptyList())

    private fun save(list: List<Pair<Long, String>>) = synchronized(LOCK) {
        prefs.edit().putString(KEY, JSONArray().apply { list.distinct().forEach { put(JSONArray().put(it.first).put(it.second)) } }.toString()).commit()
    }

    fun add(raw: Long, title: String) = synchronized(LOCK) { save(all() + (raw to title)) }
    fun remove(raw: Long, title: String) = synchronized(LOCK) { save(all().filterNot { it.first == raw && it.second == title }) }
    fun removeTitle(title: String) = synchronized(LOCK) { save(all().filterNot { it.second == title }) }
    fun renameTitle(old: String, new: String) = synchronized(LOCK) { save(all().map { if (it.second == old) it.first to new else it }) }
    /** その raw の待ちを、この並びに置きかえる */
    fun replace(raw: Long, titles: Collection<String>) = synchronized(LOCK) { save(all().filterNot { it.first == raw } + titles.map { raw to it }) }
    fun titlesOf(raw: Long): List<String> = all().filter { it.first == raw }.map { it.second }

    /**
     * 届いたラベルに人を入れる。入れた数を返す。まだ届いていないものは Google に同期を頼む
     */
    fun flush(): Int {
        val list = all()
        if (list.isEmpty()) return 0
        val cr = context.contentResolver
        val device = DeviceContacts(context)
        var done = 0
        val waiting = mutableSetOf<Account>()
        for ((raw, title) in list) runCatching {
            val acc = cr.query(ContactsContract.RawContacts.CONTENT_URI, arrayOf(ContactsContract.RawContacts.ACCOUNT_TYPE, ContactsContract.RawContacts.ACCOUNT_NAME),
                "${ContactsContract.RawContacts._ID} = ? AND ${ContactsContract.RawContacts.DELETED} = 0", arrayOf(raw.toString()), null)
                ?.use { c -> if (c.moveToFirst()) DeviceContacts.Acc(c.getString(0), c.getString(1)) else null }
            if (acc == null) { remove(raw, title); return@runCatching }
            val g = device.group(acc, title)
            if (!ready(cr, g)) { if (acc.type != null && acc.name != null) waiting += Account(acc.name, acc.type); return@runCatching }
            val has = cr.query(ContactsContract.Data.CONTENT_URI, arrayOf(ContactsContract.Data._ID),
                "${ContactsContract.Data.RAW_CONTACT_ID} = ? AND ${ContactsContract.Data.MIMETYPE} = ? AND ${ContactsContract.CommonDataKinds.GroupMembership.GROUP_ROW_ID} = ?",
                arrayOf(raw.toString(), ContactsContract.CommonDataKinds.GroupMembership.CONTENT_ITEM_TYPE, g.toString()), null)?.use { it.count > 0 } ?: false
            if (!has) cr.insert(ContactsContract.Data.CONTENT_URI, android.content.ContentValues().apply {
                put(ContactsContract.Data.RAW_CONTACT_ID, raw)
                put(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.GroupMembership.CONTENT_ITEM_TYPE)
                put(ContactsContract.CommonDataKinds.GroupMembership.GROUP_ROW_ID, g)
            })
            remove(raw, title); done++
        }
        waiting.forEach { a ->
            runCatching {
                ContentResolver.requestSync(a, ContactsContract.AUTHORITY, Bundle().apply {
                    putBoolean(ContentResolver.SYNC_EXTRAS_MANUAL, true); putBoolean(ContentResolver.SYNC_EXTRAS_EXPEDITED, true)
                })
            }
        }
        return done
    }

    companion object {
        private const val KEY = "q"
        private val LOCK = Any()

        /** 人を入れてよいラベルか。Google のアカウントでは Google に届いている（SOURCE_ID がある）ものだけ */
        fun ready(cr: ContentResolver, groupId: Long): Boolean =
            cr.query(ContentUris.withAppendedId(Groups.CONTENT_URI, groupId), arrayOf(Groups.ACCOUNT_TYPE, Groups.SOURCE_ID), null, null, null)?.use { c ->
                c.moveToFirst() && (c.getString(0) != ContactsSync.GOOGLE || !c.getString(1).isNullOrEmpty())
            } ?: false

        /** 待ちがあれば、少しずつ間をあけて付けにいく */
        fun schedule(context: Context) {
            if (LabelQueue(context).all().isEmpty()) return
            WorkManager.getInstance(context).enqueueUniqueWork("label-queue", ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<Flush>().setInitialDelay(20, TimeUnit.SECONDS)
                    .setBackoffCriteria(BackoffPolicy.LINEAR, 60, TimeUnit.SECONDS).build())
        }
    }

    class Flush(context: Context, params: WorkerParameters) : Worker(context, params) {
        override fun doWork(): Result {
            val q = LabelQueue(applicationContext)
            runCatching { q.flush() }
            return if (q.all().isEmpty()) Result.success() else Result.retry()
        }
    }
}
