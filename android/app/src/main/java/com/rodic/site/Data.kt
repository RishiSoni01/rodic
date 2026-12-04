package com.rodic.site

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "requests", primaryKeys = ["owner", "id"])
data class CachedRfi(val owner: String, val id: String, val payload: String)

@Entity(tableName = "drafts", primaryKeys = ["owner", "rfiId"])
data class Draft(val owner: String, val rfiId: String, val payload: String)

@Entity(tableName = "outbox")
data class Job(
    @PrimaryKey val id: String,
    val owner: String,
    val payload: String,
    val state: String = "PENDING",
    val message: String = "Saved on this phone",
    val uploaded: Int = 0,
)

@Dao
interface Store {
    @Query("SELECT * FROM requests WHERE owner=:owner")
    fun requests(owner: String): Flow<List<CachedRfi>>

    @Query("SELECT * FROM outbox WHERE owner=:owner ORDER BY rowid DESC")
    fun jobs(owner: String): Flow<List<Job>>

    @Query("SELECT * FROM outbox WHERE owner=:owner AND state='PENDING'")
    suspend fun pending(owner: String): List<Job>

    @Query("SELECT * FROM drafts WHERE owner=:owner AND rfiId=:id")
    suspend fun draft(owner: String, id: String): Draft?

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertDraft(d: Draft)

    @Query("SELECT count(*) FROM outbox WHERE id=:id") suspend fun queued(id: String): Int

    @Transaction
    suspend fun draft(d: Draft) {
        // A delayed autosave must not resurrect a draft after its immutable job was queued.
        val id = org.json.JSONObject(d.payload).getString("id")
        if (queued(id) == 0) insertDraft(d)
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun requests(rows: List<CachedRfi>)

    @Query("DELETE FROM requests WHERE owner=:owner") suspend fun clearRequests(owner: String)

    @Transaction
    suspend fun replaceRequests(owner: String, rows: List<CachedRfi>) {
        clearRequests(owner)
        requests(rows)
    }

    @Query("UPDATE outbox SET state='PENDING' WHERE id=:id AND state='ATTENTION'")
    suspend fun retry(id: String)

    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun enqueue(job: Job)

    @Query("DELETE FROM drafts WHERE owner=:owner AND rfiId=:id")
    suspend fun removeDraft(owner: String, id: String)

    @Transaction
    suspend fun save(job: Job, rfiId: String) {
        enqueue(job)
        removeDraft(job.owner, rfiId)
    }

    @Query(
        "UPDATE outbox SET state=:state,message=:message,uploaded=MAX(uploaded,:uploaded) WHERE id=:id AND state NOT IN ('ACCEPTED','CONFLICT')"
    )
    suspend fun progress(id: String, state: String, message: String, uploaded: Int)
}

@androidx.room.Database(
    entities = [CachedRfi::class, Draft::class, Job::class],
    version = 1,
    exportSchema = false,
)
abstract class Database : RoomDatabase() {
    abstract fun store(): Store

    companion object {
        @Volatile private var instance: Database? = null

        fun get(c: Context) =
            instance
                ?: synchronized(this) {
                    instance
                        ?: Room.databaseBuilder(
                                c.applicationContext,
                                Database::class.java,
                                "rodic.db",
                            )
                            .build()
                            .also { instance = it }
                }
    }
}

class Vault(c: Context) {
    private val prefs = c.getSharedPreferences("session", Context.MODE_PRIVATE)

    private fun key(): javax.crypto.SecretKey {
        val ks = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (!ks.containsAlias("rodic")) {
            val g = javax.crypto.KeyGenerator.getInstance("AES", "AndroidKeyStore")
            g.init(
                android.security.keystore.KeyGenParameterSpec.Builder(
                        "rodic",
                        android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or
                            android.security.keystore.KeyProperties.PURPOSE_DECRYPT,
                    )
                    .setBlockModes("GCM")
                    .setEncryptionPaddings("NoPadding")
                    .build()
            )
            g.generateKey()
        }
        return ks.getKey("rodic", null) as javax.crypto.SecretKey
    }

    fun set(owner: String, password: String) {
        val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(1, key())
        val bytes = cipher.iv + cipher.doFinal("$owner:$password".toByteArray())
        check(
            prefs
                .edit()
                .putString("owner", owner)
                .putString("secret", android.util.Base64.encodeToString(bytes, 2))
                .commit()
        ) {
            "Sign-in could not be saved. Free storage and retry."
        }
    }

    fun owner() = prefs.getString("owner", "")!!

    fun auth(): String {
        val value = prefs.getString("secret", null) ?: return ""
        val bytes = android.util.Base64.decode(value, 2)
        val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(2, key(), javax.crypto.spec.GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
        return android.util.Base64.encodeToString(
            cipher.doFinal(bytes.copyOfRange(12, bytes.size)),
            2,
        )
    }

    fun clear() {
        prefs.edit().clear().commit()
    }
}
