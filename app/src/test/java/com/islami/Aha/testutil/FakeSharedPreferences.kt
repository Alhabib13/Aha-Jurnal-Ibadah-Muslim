package com.islami.Aha.testutil

import android.content.SharedPreferences

/** SharedPreferences di memori untuk tes unit JVM (android.jar hanya berisi stub). */
class FakeSharedPreferences : SharedPreferences {
    private val data = mutableMapOf<String, Any?>()

    override fun getAll(): MutableMap<String, *> = data.toMutableMap()
    override fun getString(key: String?, defValue: String?): String? = data[key] as? String ?: defValue
    @Suppress("UNCHECKED_CAST")
    override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
        (data[key] as? Set<String>)?.toMutableSet() ?: defValues
    override fun getInt(key: String?, defValue: Int): Int = data[key] as? Int ?: defValue
    override fun getLong(key: String?, defValue: Long): Long = data[key] as? Long ?: defValue
    override fun getFloat(key: String?, defValue: Float): Float = data[key] as? Float ?: defValue
    override fun getBoolean(key: String?, defValue: Boolean): Boolean = data[key] as? Boolean ?: defValue
    override fun contains(key: String?): Boolean = data.containsKey(key)
    override fun edit(): SharedPreferences.Editor = Editor()
    override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

    private inner class Editor : SharedPreferences.Editor {
        private val ubah = mutableMapOf<String, Any?>()
        private val hapus = mutableSetOf<String>()
        private var bersihkan = false
        override fun putString(key: String, value: String?) = apply { ubah[key] = value }
        override fun putStringSet(key: String, values: MutableSet<String>?) = apply { ubah[key] = values?.toSet() }
        override fun putInt(key: String, value: Int) = apply { ubah[key] = value }
        override fun putLong(key: String, value: Long) = apply { ubah[key] = value }
        override fun putFloat(key: String, value: Float) = apply { ubah[key] = value }
        override fun putBoolean(key: String, value: Boolean) = apply { ubah[key] = value }
        override fun remove(key: String) = apply { hapus += key }
        override fun clear() = apply { bersihkan = true }
        override fun commit(): Boolean { apply(); return true }
        override fun apply() {
            if (bersihkan) data.clear()
            hapus.forEach { data.remove(it) }
            ubah.forEach { (k, v) -> if (v == null) data.remove(k) else data[k] = v }
        }
    }
}
