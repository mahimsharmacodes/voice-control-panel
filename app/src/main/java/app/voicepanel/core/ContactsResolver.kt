package app.voicepanel.core

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Shared contact lookup (calls, SMS, WhatsApp...). Loads the phone-number list once,
 * caches it in memory, and fuzzy-matches spoken names.
 */
class ContactsResolver(private val context: Context) {

    data class Contact(
        val id: Long,
        val name: String,
        val number: String,
        val label: String?,      // "Mobile", "Home"... or custom label
        val isPrimary: Boolean,
    )

    data class Candidate(val contact: Contact, val score: Double)

    @Volatile private var cache: List<Contact>? = null

    fun invalidate() { cache = null }

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED

    suspend fun all(): List<Contact> {
        cache?.let { return it }
        if (!hasPermission()) throw HandlerException("I need the contacts permission. Open setup to grant it.")
        val list = withContext(Dispatchers.IO) { load() }
        cache = list
        return list
    }

    private fun load(): List<Contact> {
        val out = ArrayList<Contact>()
        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.TYPE,
                ContactsContract.CommonDataKinds.Phone.LABEL,
                ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY,
            ),
            null, null, null,
        )?.use { c ->
            while (c.moveToNext()) {
                val name = c.getString(1) ?: continue
                val number = c.getString(2) ?: continue
                val label = ContactsContract.CommonDataKinds.Phone.getTypeLabel(
                    context.resources, c.getInt(3), c.getString(4)
                )?.toString()
                out += Contact(c.getLong(0), name, number, label, c.getInt(5) != 0)
            }
        }
        // De-duplicate the same number stored twice in one contact.
        return out.distinctBy { it.id to it.number.filter(Char::isDigit).takeLast(10) }

    }

    /**
     * Best matches for a spoken name, best first. Several entries can share a contact id
     * (one per number). Scores: 1.0 exact, 0.9 prefix, 0.8 all words present, lower = fuzzy.
     */
    suspend fun find(spokenName: String, limit: Int = 5, minScore: Double = 0.6): List<Candidate> {
        val q = NameMatcher.norm(spokenName)
        if (q.isEmpty()) return emptyList()
        return all().map { Candidate(it, NameMatcher.score(q, NameMatcher.norm(it.name))) }
            .filter { it.score >= minScore }
            .sortedWith(compareByDescending<Candidate> { it.score }.thenByDescending { it.contact.isPrimary })
            .take(limit)
    }

    /** Distinct people among [candidates] (by contact id), keeping order. */
    fun people(candidates: List<Candidate>): List<Candidate> = candidates.distinctBy { it.contact.id }
}
