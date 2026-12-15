package kr.chae.korean

import android.content.*
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.FileNotFoundException

class SourceProvider: ContentProvider(){
    companion object { val source=Uri.parse("content://kr.chae.korean.lab.source/CHAE-source.zip") }
    override fun onCreate()=true
    override fun getType(uri:Uri)=if(uri==source)"application/zip" else null
    @Synchronized private fun bundle(uri:Uri):File{
        if(uri!=source)throw FileNotFoundException()
        val c=requireNotNull(context)
        val file=File(c.cacheDir,"code-"+c.packageManager.getPackageInfo(c.packageName,0).lastUpdateTime+".zip")
        if(!file.exists()){
            val part=File.createTempFile("code",".tmp",c.cacheDir)
            try{
                c.assets.open("CHAE-source.zip").use { from->part.outputStream().use{from.copyTo(it)} }
                check(part.renameTo(file))
            }finally{part.delete()}
        }
        return file
    }
    override fun openFile(uri:Uri,mode:String):ParcelFileDescriptor{
        if(mode!="r")throw FileNotFoundException()
        return ParcelFileDescriptor.open(bundle(uri),ParcelFileDescriptor.MODE_READ_ONLY)
    }
    override fun query(uri:Uri,p:Array<out String>?,s:String?,a:Array<out String>?,o:String?):MatrixCursor{
        val size=bundle(uri).length()
        val cols=p?:arrayOf(OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE)
        return MatrixCursor(cols).apply{addRow(cols.map{when(it){
            OpenableColumns.DISPLAY_NAME->"CHAE-source.zip"
            OpenableColumns.SIZE->size
            else->null
        }})}
    }
    override fun insert(u:Uri,v:ContentValues?):Uri?=throw UnsupportedOperationException()
    override fun update(u:Uri,v:ContentValues?,s:String?,a:Array<out String>?):Int=throw UnsupportedOperationException()
    override fun delete(u:Uri,s:String?,a:Array<out String>?):Int=throw UnsupportedOperationException()
}
