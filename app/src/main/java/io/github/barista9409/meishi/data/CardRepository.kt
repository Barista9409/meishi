package io.github.barista9409.meishi.data

import android.content.Context
import kotlinx.coroutines.flow.Flow

class CardRepository(context: Context) {
    private val appContext = context.applicationContext
    private val dao = AppDatabase.get(context).cards()
    val images = ImageStore(context)

    fun observeAll(): Flow<List<Card>> = dao.observeAll()
    fun observe(id: Long): Flow<Card?> = dao.observe(id)
    suspend fun get(id: Long) = dao.get(id)
    suspend fun getAll() = dao.getAll()
    suspend fun getByUid(uid: String) = dao.getByUid(uid)
    suspend fun count() = dao.count()

    suspend fun add(card: Card): Long {
        val now = System.currentTimeMillis()
        return dao.insert(card.copy(id = 0, createdAt = card.createdAt.takeIf { it > 0 } ?: now, updatedAt = now).withSearchText())
            .also { changed() }
    }

    suspend fun save(card: Card) {
        dao.update(card.copy(updatedAt = System.currentTimeMillis()).withSearchText())
        changed()
    }

    suspend fun delete(card: Card) {
        dao.delete(card.id)
        images.delete(card.frontImage)
        images.delete(card.backImage)
        changed()
    }

    /** 名刺だけ消して画像は残す（「最近の変更」から戻せるように） */
    suspend fun deleteKeepImages(card: Card) {
        dao.delete(card.id)
        changed()
    }

    /** 名刺が変わったら、少しあとに GitHub と同期する（設定してあるときだけ） */
    private fun changed() {
        io.github.barista9409.meishi.sync.SyncWorker.requestSoon(appContext)
        io.github.barista9409.meishi.contacts.ContactsWorker.requestSoon(appContext)
        io.github.barista9409.meishi.backup.BackupWorker.requestListSoon(appContext)
    }

    /** 同期で受け取った名刺を、更新日時を変えずに入れる（入れたことで、また送り返さないように） */
    suspend fun putFromSync(card: Card): Card {
        val old = dao.getByUid(card.uid)
        val c = card.copy(id = old?.id ?: 0).withSearchText()
        io.github.barista9409.meishi.contacts.ContactsWorker.requestSoon(appContext)
        return if (old == null) c.copy(id = dao.insert(c)) else c.also { dao.update(it) }
    }

    /** 同期で名刺を受け取り終えたら、名刺一覧を1回だけ書き直す（1枚ごとにはしない） */
    fun receivedFromSync() = io.github.barista9409.meishi.backup.BackupWorker.requestListSoon(appContext)

    /** 同期で消す。画像は残す（「最近の変更」から戻したときに画像も戻るように） */
    suspend fun deleteFromSync(card: Card) {
        io.github.barista9409.meishi.contacts.ContactsWorker.requestSoon(appContext)
        dao.delete(card.id)
    }

    /** 同じ人の名刺らしいものを探す（メールアドレスが同じ、または名前と会社が同じ） */
    suspend fun findDuplicate(card: Card, all: List<Card>? = null): Card? {
        val list = all ?: dao.getAll()
        val email = card.email.trim().lowercase()
        val nameKey = Normalizer.forSearch(card.name)
        val companyKey = Normalizer.forSearch(card.company)
        return list.firstOrNull { other ->
            other.id != card.id && (
                (email.isNotEmpty() && other.email.trim().lowercase() == email) ||
                    (nameKey.isNotEmpty() && Normalizer.forSearch(other.name) == nameKey &&
                        Normalizer.forSearch(other.company) == companyKey)
                )
        }
    }
}
