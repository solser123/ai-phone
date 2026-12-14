package kr.chae.korean
import android.security.keystore.*
import java.security.KeyStore
import javax.crypto.*
import javax.crypto.spec.GCMParameterSpec
import android.util.AtomicFile
import java.io.File
import org.json.JSONObject

class Vault(dir:File) {
    private val file=AtomicFile(File(dir,"private.bin"))
    private val key by lazy {
        val k=KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        k.getKey("chae05",null) as? SecretKey ?: KeyGenerator.getInstance("AES","AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder("chae05",3).setKeySize(256)
                .setBlockModes("GCM").setEncryptionPaddings("NoPadding").build())
        }.generateKey()
    }
    private fun cipher()=Cipher.getInstance("AES/GCM/NoPadding")
    fun load():JSONObject {
        if(!file.baseFile.exists()) return JSONObject()
        val bytes=file.readFully()
        val c=cipher()
        c.init(Cipher.DECRYPT_MODE,key,GCMParameterSpec(128,bytes.copyOf(12)))
        return JSONObject(String(c.doFinal(bytes,12,bytes.size-12),Charsets.UTF_8))
    }
    fun save(data:JSONObject){
        val c=cipher()
        c.init(Cipher.ENCRYPT_MODE,key)
        val bytes=c.iv+c.doFinal(data.toString().toByteArray())
        val stream=file.startWrite()
        try {stream.write(bytes);file.finishWrite(stream)}
        catch(e:Exception){file.failWrite(stream);throw e}
    }
}
