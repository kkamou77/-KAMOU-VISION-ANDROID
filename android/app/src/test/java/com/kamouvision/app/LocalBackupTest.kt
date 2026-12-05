package com.kamouvision.app

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertThrows
import org.junit.Test
import java.lang.reflect.Proxy

class LocalBackupTest {
    private val untouchedPreferences: SharedPreferences = Proxy.newProxyInstance(
        SharedPreferences::class.java.classLoader,
        arrayOf(SharedPreferences::class.java)
    ) { _, _, _ -> throw AssertionError("Preferences must not be touched for invalid input") } as SharedPreferences

    private fun document(version: Int = LocalBackup.VERSION, favorites: JSONArray = JSONArray()): String {
        val data = JSONObject()
            .put("favorite_ids", favorites)
            .put("application_statuses", JSONObject())
            .put("application_updated_at", JSONObject())
            .put("profile", JSONObject())
        return JSONObject()
            .put("format", LocalBackup.FORMAT)
            .put("version", version)
            .put("created_at", 1L)
            .put("data", data)
            .toString()
    }

    @Test
    fun rejectsUnsupportedVersionBeforeWriting() {
        assertThrows(IllegalArgumentException::class.java) {
            LocalBackup.import(untouchedPreferences, document(version = 999))
        }
    }

    @Test
    fun rejectsBlankFavoriteIdBeforeWriting() {
        assertThrows(IllegalArgumentException::class.java) {
            LocalBackup.import(untouchedPreferences, document(favorites = JSONArray().put("")))
        }
    }

    @Test
    fun rejectsUnknownDataFieldBeforeWriting() {
        val root = JSONObject(document())
        root.getJSONObject("data").put("api_token", "must-not-be-imported")
        assertThrows(IllegalArgumentException::class.java) {
            LocalBackup.import(untouchedPreferences, root.toString())
        }
    }

    @Test
    fun rejectsOversizedBackupBeforeParsing() {
        assertThrows(IllegalArgumentException::class.java) {
            LocalBackup.import(untouchedPreferences, " ".repeat(LocalBackup.MAX_BYTES + 1))
        }
    }
}
