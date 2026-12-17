package com.olgun.metinfarki

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class HistoryItem(val date: Long, val old: String, val new: String, val options: Options)

class History(context: Context) {
    private val file = AtomicFile(File(context.filesDir,"history.enc"))
    private val alias = "metinfarki_history_v1"
    private fun key(): SecretKey {
        val ks=KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(alias,null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
            generateKey()
        }
    }
    fun read(): List<HistoryItem> {
        if(!file.baseFile.exists()) return emptyList()
        val bytes=file.readFully()
        require(bytes.size>=29 && bytes[0]==1.toByte()) { "Geçmiş dosyası açılamadı." }
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,bytes,1,12))
        val data=JSONArray(cipher.doFinal(bytes,13,bytes.size-13).toString(Charsets.UTF_8))
        return (0 until data.length()).map { i ->
            val j=data.getJSONObject(i)
            HistoryItem(j.getLong("date"),j.getString("old"),j.getString("new"),Options(Level.valueOf(j.getString("level")),j.getBoolean("case"),j.getBoolean("space"),j.getBoolean("punct")))
        }
    }
    fun save(item: HistoryItem) {
        val list=(listOf(item)+read()).take(15)
        val json=JSONArray()
        list.forEach {
            json.put(JSONObject().put("date",it.date).put("old",it.old).put("new",it.new)
                .put("level",it.options.level.name).put("case",it.options.ignoreCase).put("space",it.options.ignoreSpace).put("punct",it.options.ignorePunctuation))
        }
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE,key())
        val encrypted=cipher.doFinal(json.toString().toByteArray(Charsets.UTF_8))
        require(cipher.iv.size==12)
        val stream=file.startWrite()
        try { stream.write(byteArrayOf(1)); stream.write(cipher.iv); stream.write(encrypted); file.finishWrite(stream) }
        catch(e:Exception) { file.failWrite(stream); throw e }
    }
    fun clear() {
        file.delete()
        val ks=KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        ks.deleteEntry(alias)
    }
}
