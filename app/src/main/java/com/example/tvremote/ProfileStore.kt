package com.example.tvremote

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class ProfileStore(context: Context) {
    private val prefs=context.getSharedPreferences("profiles_v1",Context.MODE_PRIVATE)
    /** One damaged entry is skipped; it must not make every other saved computer disappear. */
    @Synchronized fun read():List<Profile> {
        val a=runCatching { JSONArray(prefs.getString("items","[]")) }.getOrElse { return emptyList() }
        return (0 until a.length()).mapNotNull { i -> runCatching { a.getJSONObject(i).let { Profile(it.getString("id"),it.getString("name"),it.getString("host"),it.getInt("port"),it.optString("username"),it.optBoolean("saved")) } }.getOrNull() }
    }
    @Synchronized fun save(p:Profile) = saveAll(read().filterNot { it.id==p.id }+p)
    @Synchronized fun delete(id:String) { saveAll(read().filterNot { it.id==id }); CredentialVault.remove(id) }
    private fun saveAll(list:List<Profile>) { val a=JSONArray(); list.forEach { a.put(JSONObject().put("id",it.id).put("name",it.name).put("host",it.host).put("port",it.port).put("username",it.username).put("saved",it.saved)) }; check(prefs.edit().putString("items",a.toString()).commit()) }
}

object CredentialVault {
    private const val PREF="credential_vault_v1"; private const val ALIAS="remote_desk_aes_gcm_v1"
    private var appContext:Context?=null
    fun initialize(context:Context) { appContext=context.applicationContext }
    private fun key():SecretKey {
        val ks=KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS,null) as? SecretKey)?.let{return it}
        val gen=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore")
        gen.init(KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setRandomizedEncryptionRequired(true).build())
        return gen.generateKey()
    }
    @Synchronized fun put(id:String, secret:String) {
        val ctx=appContext ?: error("Credential vault is not initialized")
        val target=ctx.getSharedPreferences(PREF,Context.MODE_PRIVATE)
        if(secret.isEmpty()) { target.edit().remove(id).apply(); return }
        val c=Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE,key()); c.updateAAD(id.toByteArray(Charsets.UTF_8)); val encrypted=c.doFinal(secret.toByteArray(Charsets.UTF_8))
        val value=Base64.encodeToString(c.iv,Base64.NO_WRAP)+":"+Base64.encodeToString(encrypted,Base64.NO_WRAP)
        check(target.edit().putString(id,value).commit()) { "Could not save encrypted credential" }
    }
    /** Like [put], but reports a keystore or storage failure instead of throwing. */
    fun tryPut(id:String, secret:String):Boolean = runCatching { put(id,secret) }.isSuccess
    @Synchronized fun getForConnection(id:String):CharArray? {
        val ctx=appContext ?: return null
        val value=ctx.getSharedPreferences(PREF,Context.MODE_PRIVATE).getString(id,null) ?: return null
        return try { val parts=value.split(':',limit=2); require(parts.size==2); val iv=Base64.decode(parts[0],Base64.NO_WRAP); val data=Base64.decode(parts[1],Base64.NO_WRAP); val c=Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,iv)); c.updateAAD(id.toByteArray(Charsets.UTF_8)); c.doFinal(data).toString(Charsets.UTF_8).toCharArray() } catch (_:Exception) { null }
    }
    @Synchronized fun remove(id:String) { appContext?.getSharedPreferences(PREF,Context.MODE_PRIVATE)?.edit()?.remove(id)?.apply() }
}


/** Decides whether an edited computer may keep the password saved for it. */
internal object SavedPassword {
    fun stillApplies(before: Profile?, host: String, port: Int, username: String): Boolean =
        before != null && before.saved && before.host.equals(host, ignoreCase = true) &&
            before.port == port && before.username.equals(username, ignoreCase = true)
}