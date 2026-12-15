package kr.chae.connect
import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.*
import org.json.JSONObject
import java.net.URL
import javax.net.ssl.HttpsURLConnection

class Rates:Activity(){
 override fun onCreate(state:Bundle?){
    super.onCreate(state)
    if(callingPackage!="kr.chae.korean.lab" || packageManager.checkSignatures(packageName,"kr.chae.korean")!=0){finish();return}
    val page=LinearLayout(this).apply{orientation=1;setPadding(55,160,55,50)}
    val note=TextView(this).apply{textSize=19f;text="공개 환율 가져오기\n\nFrankfurter에 미국 달러 기준 원화·엔화·유로 환율을 요청합니다. 서버에 접속 시각과 IP가 노출될 수 있습니다. 대화나 업무 기록은 받지 않습니다."}
    page.addView(note)
    page.addView(Button(this).apply{
        text="조회하고 채비서로 돌아가기"
        setOnClickListener{
            isEnabled=false
            Thread{
                try{
                    val c=URL("https://api.frankfurter.dev/v1/latest?base=USD&symbols=KRW,JPY,EUR").openConnection() as HttpsURLConnection
                    c.connectTimeout=10000;c.readTimeout=10000;c.instanceFollowRedirects=false
                    val json=try{
                        check(c.responseCode==200)
                        c.inputStream.bufferedReader().use{val buf=CharArray(8192);var n=0;while(n<buf.size){val r=it.read(buf,n,buf.size-n);if(r<0)break;n+=r};require(n<buf.size);JSONObject(String(buf,0,n))}
                    }finally{c.disconnect()}
                    require(json.getString("base")=="USD" && json.getDouble("amount")==1.0)
                    val data=Intent().putExtra("day",java.time.LocalDate.parse(json.getString("date")).toString())
                    for(k in listOf("KRW","JPY","EUR")){
                        val v=json.getJSONObject("rates").getDouble(k)
                        require(v>0 && v<100000);data.putExtra(k,v)
                    }
                    runOnUiThread{setResult(RESULT_OK,data);finish()}
                }catch(e:Exception){runOnUiThread{note.text="조회 실패 · 연결 상태와 제공처를 확인하세요.";isEnabled=true}}
            }.start()
        }
    })
    page.addView(Button(this).apply{text="취소";setOnClickListener{finish()}})
    setContentView(page)
 }
}
