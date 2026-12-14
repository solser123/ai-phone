package kr.chae.korean

import android.app.Activity
import android.app.AlertDialog
import android.speech.*
import android.speech.tts.TextToSpeech
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import android.widget.*
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import java.io.File
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val vault by lazy { Vault(noBackupFilesDir) }
    private var db=org.json.JSONObject()
    private val rooms=arrayOf("개인","현장","사업","경제")
    private var room="개인"
    private val history by lazy { TextView(this).apply { textSize=16f;setPadding(16,24,16,24);setBackgroundColor(0xffe9f3ef.toInt());setTextColor(0xff12392e.toInt()) } }
    private var speech:SpeechRecognizer?=null
    private var tts:TextToSpeech?=null
    private var unlocked=false
    private var prompting=false
    private fun showHistory(){
        brief.text=top()+if(rates.isBlank()) "" else "\n"+rates
        history.text="  $room  ·  최근 대화\n\n"+db.optString(room,"아직 대화가 없습니다.").takeLast(900)
    }
    private fun saveField(k:String,v:String){
        try{
            val next=org.json.JSONObject(db.toString()).put(k,v)
            vault.save(next)
            db=next
            showHistory()
        }catch(e:Exception){toast("저장 실패 · 저장 공간을 확인하세요.")}
    }
    private fun toast(s:String)=Toast.makeText(this,s,Toast.LENGTH_LONG).show()
    override fun onStart(){
        super.onStart()
        if(unlocked || prompting)return
        prompting=true
        android.hardware.biometrics.BiometricPrompt.Builder(this)
            .setTitle("채비서 잠금 해제").setAllowedAuthenticators(
                android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG or
                android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL)
            .build().authenticate(android.os.CancellationSignal(),mainExecutor,object:android.hardware.biometrics.BiometricPrompt.AuthenticationCallback(){
                override fun onAuthenticationSucceeded(result:android.hardware.biometrics.BiometricPrompt.AuthenticationResult){
                    prompting=false
                    try{db=vault.load();showHistory();unlocked=true;window.decorView.visibility=0}
                    catch(e:Exception){toast("기억을 열 수 없습니다. 앱 데이터를 지우지 마세요.");finish()}
                }
                override fun onAuthenticationError(code:Int,msg:CharSequence){toast("기기 잠금 인증이 필요합니다.");finish()}
            })
    }
    override fun onStop(){
        unlocked=false
        window.decorView.visibility=4
        tts?.stop()
        speech?.cancel()
        super.onStop()
    }
    private fun button(s:String,f:()->Unit)=Button(this).apply {text=s;setOnClickListener { if(unlocked && select.isEnabled) f() }}
    private fun actions():LinearLayout{
        val box=LinearLayout(this).apply {orientation=1}
        fun row(vararg buttons:Button){
            val line=LinearLayout(this)
            buttons.forEach {line.addView(it,LinearLayout.LayoutParams(0,-2,1f))}
            box.addView(line)
        }
        row(button("대화방"){
            AlertDialog.Builder(this).setTitle("대화방 선택").setItems(rooms){_,n->
                room=rooms[n];showHistory();output.text="";input.setText("");tts?.stop()
            }.show()
        },button("내 기억"){
            val e=EditText(this).apply {hint="비서 이름, 말투, 직업, 목표 등";setText(db.optString("profile"));isSaveEnabled=false;imeOptions=16777216;filters=arrayOf(android.text.InputFilter.LengthFilter(500))}
            val d=AlertDialog.Builder(this).setTitle("모든 대화방에 적용할 기억").setView(e)
                .setPositiveButton("저장"){_,_->saveField("profile",e.text.toString())}
                .setNeutralButton("기억 삭제"){_,_->saveField("profile","")}.setNegativeButton("취소",null).create()
            d.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            d.show()
        },button("대화 삭제"){
            AlertDialog.Builder(this).setMessage("$room 대화 기록을 삭제할까요?").setPositiveButton("삭제"){_,_->saveField(room,"");output.text="";input.setText("");tts?.stop()}.setNegativeButton("취소",null).show()
        })
        row(button("말하기"){listen()},button("읽기"){
            val t=tts
            val voice=t?.voices?.firstOrNull {it.locale.language=="ko" && !it.isNetworkConnectionRequired && "notInstalled" !in it.features.orEmpty()}
            if(t==null || voice==null || t.setVoice(voice)!=0)toast("기기에 한국어 오프라인 음성이 필요합니다.")
            else t.speak(output.text.toString().take(3900),0,null,"reply")
        },button("개발 요청"){development()})
        row(button("업무 추가"){newTask()},button("업무 목록"){taskList()},button("환율 조회"){publicInfo()})
        return box
    }
    private var rates=""
    private val today get()=java.time.LocalDate.now()
    private fun tasks()=org.json.JSONArray(db.optString("tasks","[]"))
    private fun items(a:org.json.JSONArray)=(0 until a.length()).map{a.getJSONObject(it)}
    private fun top():String{
        val all=items(tasks())
        val pending=all.filter{!it.getBoolean("done")}.sortedBy{it.getString("day")}
        val favorite=all.filter{it.getBoolean("done")}.groupingBy{it.getString("text")}.eachCount()
            .filter{it.value>=2}.maxByOrNull{it.value}
        val suggest=if(favorite!=null && pending.none{it.getString("text")==favorite.key})
            "\n반복 추천 · "+favorite.key+" ("+favorite.value+"회 완료)" else ""
        return "미완료 "+pending.size+"건 · 기한 경과 "+pending.count{it.getString("day")<today.toString()}+"건\n"+
            pending.take(4).joinToString("\n"){it.getString("day")+"  "+it.getString("text")}+suggest
    }
    private val brief by lazy { TextView(this).apply{ textSize=16f;setPadding(24,24,24,24);setTextColor(0xffffffff.toInt());setBackgroundColor(0xff174b43.toInt()) } }
    private fun secure(b:AlertDialog.Builder){
        val d=b.create()
        d.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        d.show()
    }
    private fun newTask(){
        val e=EditText(this).apply{hint="예: 납품 확인";isSaveEnabled=false;imeOptions=16777216;filters=arrayOf(android.text.InputFilter.LengthFilter(80))}
        val a=tasks()
        val all=items(a)
        val frequent=all.filter{it.getBoolean("done")}.groupingBy{it.getString("text")}.eachCount().filter{it.value>=2}.maxByOrNull{it.value}
        if(frequent!=null && all.none{!it.getBoolean("done") && it.getString("text")==frequent.key})e.setText(frequent.key)
        secure(AlertDialog.Builder(this).setTitle("할 일 등록").setView(e).setNegativeButton("취소",null).setPositiveButton("날짜 선택"){_,_->
            val t=e.text.toString().trim()
            if(t.isEmpty()){toast("업무명을 입력하세요.");return@setPositiveButton}
            android.app.DatePickerDialog(this,{_,y,m,d->
                val day=java.time.LocalDate.of(y,m+1,d).toString()
                if(all.any{!it.getBoolean("done") && it.getString("text")==t && it.getString("day")==day})toast("중복된 일정입니다.")
                else saveField("tasks",a.put(org.json.JSONObject().put("text",t).put("day",day).put("done",false)).toString())
            },today.year,today.monthValue-1,today.dayOfMonth).show()
        })
    }
    private fun taskList(){
        val a=tasks()
        val list=items(a)
        if(list.isEmpty()){newTask();return}
        val ids=list.indices.sortedBy{list[it].getBoolean("done").toString()+list[it].getString("day")}
        val labels=ids.map{val o=list[it];(if(o.getBoolean("done"))"완료 " else "예정 ")+o.getString("day")+" "+o.getString("text")}.toTypedArray()
        secure(AlertDialog.Builder(this).setTitle("전체 업무").setItems(labels){_,n->
            val i=ids[n];val o=list[i];val done=o.getBoolean("done")
            secure(AlertDialog.Builder(this).setTitle(labels[n]).setPositiveButton(if(done)"다시 열기" else "완료"){_,_->o.put("done",!done);saveField("tasks",a.toString())}
                .setNeutralButton("삭제"){_,_->a.remove(i);saveField("tasks",a.toString())}.setNegativeButton("취소",null))
        })
    }
    private fun publicInfo(){
        val pkg="kr.chae.connect"
        if(packageManager.checkSignatures(packageName,pkg)!=0){toast("같은 서명의 채비서 공개정보 앱을 먼저 설치하세요.");return}
        try{startActivityForResult(Intent().setClassName(pkg,"kr.chae.connect.Rates"),51)}
        catch(e:Exception){toast("공개정보 앱을 열 수 없습니다.")}
    }
    private fun development(){
        val choices=arrayOf("한국어 응답 개선","음성 인식 오류 점검","업무 추천 개선","오프라인 속도 개선","대화 화면 개선","새 기능 협의","회귀 테스트 및 코드 검토")
        AlertDialog.Builder(this).setTitle("개발 요청 · 항목 선택").setItems(choices){_,n->
            val spec="CHAE Android 1.1.0 · DEV-"+(n+1)+" · "+choices[n]+"\n첨부된 소스 또는 CHAE 프로젝트 기준으로 작업해 주세요. 가상 데이터로 재현하고 변경 내용과 테스트 결과를 보고해 주세요. 저장 형식 호환, 본체 인터넷 차단, 기기 내 처리 원칙을 유지하고 스마트폰 제어는 제외하세요."
            fun share(code:Boolean){
                val send=Intent(Intent.ACTION_SEND).setPackage("com.openai.chatgpt")
                    .setType(if(code)"application/zip" else "text/plain")
                    .putExtra(Intent.EXTRA_TEXT,spec)
                if(code){
                    send.putExtra(Intent.EXTRA_STREAM,SourceProvider.source)
                    send.clipData=android.content.ClipData.newRawUri("CHAE",SourceProvider.source)
                    send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                try{startActivity(send)}
                catch(e:Exception){toast("ChatGPT가 이 형식을 열지 못했습니다. 요청만 보내거나 복사해 주세요.")}
            }
            AlertDialog.Builder(this).setTitle("ChatGPT로 전달할 내용").setMessage(spec+"\n\n소스 포함을 선택하면 앱에 내장된 개발 코드와 문서도 외부 앱에 전달됩니다. 대화·기억·모델·키는 제외합니다. ChatGPT에서 확인 후 전송하세요. 뒤로 가면 취소됩니다.")
                .setPositiveButton("소스 포함"){_,_->share(true)}
                .setNeutralButton("요청만"){_,_->share(false)}
                .setNegativeButton("복사"){_,_->getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("개발 요청",spec));toast("요청 문구를 복사했습니다.")}.show()
        }.show()
    }
    private fun listen(){
        if(checkSelfPermission("android.permission.RECORD_AUDIO")!=0){requestPermissions(arrayOf("android.permission.RECORD_AUDIO"),7);toast("허용 후 말하기를 다시 누르세요.");return}
        if(!SpeechRecognizer.isOnDeviceRecognitionAvailable(this)){toast("기기 내 음성 인식을 지원하지 않습니다.");return}
        tts?.stop()
        speech?.destroy()
        try{
        speech=SpeechRecognizer.createOnDeviceSpeechRecognizer(this).apply{
            setRecognitionListener(object:RecognitionListener{
                override fun onResults(b:Bundle){
                    val s=b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?:return
                    if(unlocked)route(s)
                }
                override fun onError(n:Int){toast("음성 인식 실패 $n · 한국어 오프라인 팩을 확인하세요.")}
                override fun onReadyForSpeech(b:Bundle){toast("지금 말씀하세요.")}
                override fun onBeginningOfSpeech(){}
                override fun onRmsChanged(v:Float){}
                override fun onBufferReceived(b:ByteArray){}
                override fun onEndOfSpeech(){}
                override fun onPartialResults(b:Bundle){}
                override fun onEvent(n:Int,b:Bundle){}
            })
            startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE,"ko-KR").putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true))
        }
        }catch(e:Exception){toast("기기 내 음성 인식을 시작할 수 없습니다.")}
    }
    private fun route(s:String):Boolean{
        val text=s.removePrefix("채비서").removePrefix("야").trim()
        if(!ready())toast("질문하려면 모델을 먼저 등록하세요.") else input.setText(text)
        return false
    }
    private val worker = Executors.newSingleThreadExecutor()
    private val model by lazy { File(noBackupFilesDir, "local.litertlm") }
    private lateinit var output: TextView
    private lateinit var input: EditText
    private lateinit var ask: Button
    private lateinit var select: Button

    private lateinit var guide: TextView
    private lateinit var sample: Button
    private var engine: Engine? = null
    private fun ready() = model.isFile && model.canRead() && model.length() == 1597922856L
    private fun refresh() {
        val ok = ready()
        guide.text = if(ok) "✓ 기기에 저장된 모델 사용 중 · 바로 질문하세요." else
            "다운로드 폴더에서 Qwen으로 시작하고 .litertlm으로 끝나는 파일을 한 번만 선택하세요."
        select.visibility = if(ok) android.view.View.GONE else android.view.View.VISIBLE
        for(v in listOf(input,sample,ask)) {
            v.visibility = if(ok) android.view.View.VISIBLE else android.view.View.GONE
            v.isEnabled = ok
        }
    }
    private val watch = object : Runnable {
        override fun run() {
            if(isDestroyed || isFinishing) return
            if(ready()) {
                if(select.isEnabled && select.visibility == android.view.View.VISIBLE) {
                    refresh()
                    output.text = "저장 완료 · 다시 선택할 필요가 없습니다."
                }
            } else guide.postDelayed(this,1500)
        }
    }
    override fun onResume() {
        super.onResume()
        if(!ready() || select.visibility == android.view.View.VISIBLE) guide.post(watch)
    }
    override fun onPause() {
        guide.removeCallbacks(watch)
        super.onPause()
    }
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        window.decorView.visibility=4
        tts=TextToSpeech(this){ }
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48,80,48,48)
        }
        val title = TextView(this).apply { text = "채비서 한국어"; textSize = 25f }
        val help = Button(this).apply {
            text = "도움말 보기 · 이 화면만 캡처 가능"
            setOnClickListener { startActivity(Intent(this@MainActivity,HelpActivity::class.java).putExtra("ready",ready())) }
        }
        guide = TextView(this).apply {
            textSize = 16f
            text = "처음 한 번만 설정해 주세요.\n아래 버튼을 누르고 ‘다운로드’에서 이름이 Qwen으로 시작하고 .litertlm으로 끝나는 파일을 선택하세요."
        }
        output = TextView(this).apply {
            textSize = 17f
            text = if(ready()) "준비 완료 · 위에서 질문하세요." else "① 인공지능 파일을 먼저 선택하세요."
        }
        select = Button(this).apply {
            text = "① 다운로드한 파일 선택"
            setOnClickListener {
                startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    type = "*/*"
                    addCategory(Intent.CATEGORY_OPENABLE)
                    putExtra(Intent.EXTRA_LOCAL_ONLY,true)
                }, 10)
            }
        }
        input = EditText(this).apply {
            isEnabled = ready()
            hint = "여기에 질문을 적으세요"
            isSaveEnabled = false
            imeOptions = android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        }
        ask = Button(this).apply {
            text = "채비서에게 물어보기"
            isEnabled = ready()
            setOnClickListener {
                val message = input.text.toString().trim()
                if(message.isNotBlank() && route(message)) return@setOnClickListener
                val current=room
                val context="전체 업무 요약 "+top().take(400)+" "+rates+" "+db.optString("profile")+"\n최근 대화 "+db.optString(current).takeLast(900)
                if(message.isEmpty()) input.error = "질문을 먼저 입력하세요" else work("모델을 실행하고 있습니다") {
                    val start = android.os.SystemClock.elapsedRealtime()
                    val active = engine ?: Engine(EngineConfig(modelPath = model.absolutePath)).also {
                        try { it.initialize() } catch(t:Throwable) { it.close(); throw t }
                        engine = it
                    }
                    val response = active.createConversation().use {
                            val first = it.sendMessage("당신은 개인 비서 채비서입니다. 반드시 자연스러운 한국어로만 짧게 답하세요. 사용자 설정과 맥락: $context\n이번 질문은 다음과 같습니다.\n$message").toString()
                            if(first.any { c -> c in '가'..'힣' }) first else {
                                val second = it.sendMessage("방금 답변을 한글 문장으로 다시 작성하세요.").toString()
                                if(second.any { c -> c in '가'..'힣' }) second else "안내 04 · 한국어 답변을 만들지 못했습니다. 질문을 짧게 바꿔 주세요."
                            }
                    }
                    runOnUiThread {
                        if(!isDestroyed){
                            saveField(current,(db.optString(current)+"\n나 · "+message+"\n채비서 · "+response+"\n").takeLast(12000))
                            input.setText("")
                        }
                    }
                    response + "\n\n처리 시간 " + (android.os.SystemClock.elapsedRealtime() - start) + " ms"
                }
            }
        }
        sample = Button(this).apply {
            text = "예시 질문 넣기"
            setOnClickListener { input.setText("채비서야, 한국어로 인사해 줘.") }
        }
        for(view in listOf(title,brief,actions(),guide,select,input,ask,output,history,sample,help)) layout.addView(view)
        refresh()
        layout.setOnApplyWindowInsetsListener { v, w ->
            val i = w.getInsets(android.view.WindowInsets.Type.systemBars())
            v.setPadding(42+i.left,36+i.top,42+i.right,48+i.bottom)
            w
        }
        setContentView(ScrollView(this).apply { addView(layout) })
    }

    override fun onActivityResult(code:Int, result:Int, data:Intent?) {
        super.onActivityResult(code,result,data)
        if(code==51 && result==RESULT_OK && data!=null){
            val day=java.time.LocalDate.parse(data.getStringExtra("day"))
            rates="Frankfurter · $day · USD 1\n"+listOf("KRW","JPY","EUR").joinToString("  "){it+" "+data.getDoubleExtra(it,0.0)}
            if(unlocked)showHistory()
            return
        }
        if(code != 10 || result != RESULT_OK) return
        val uri = data?.data ?: return
        work("모델을 복사하고 있습니다") {
            val sha = java.security.MessageDigest.getInstance("SHA-256")
            val temp = File.createTempFile("import", ".part", noBackupFilesDir)
            try {
                requireNotNull(contentResolver.openInputStream(uri)).use { source ->
                    temp.outputStream().use { target ->
                        val buffer = ByteArray(262144)
                        var count = 0L
                        while (true) {
                            val n = source.read(buffer)
                            if(n < 0) break
                            count += n
                            if(count > 1597922856L) return@work "안내 01 · 다른 파일입니다. 다운로드한 인공지능 파일을 다시 선택하세요."
                            sha.update(buffer,0,n)
                            target.write(buffer,0,n)
                        }
                    }
                }
                val hash = sha.digest().joinToString("") { "%02x".format(it) }
                if(hash != "c4a9b7289365ab80fe599b844b77ad253eb3c53fb0e5d963d699146a6f01255e")
                    return@work "안내 01 · 파일이 일치하지 않습니다. 다운로드를 마친 뒤 다시 선택하세요."
                check(temp.length()>0 && temp.renameTo(model))
                "준비 완료 · 예시 질문 넣기를 누른 뒤 채비서에게 물어보기를 누르세요."
            } finally { temp.delete() }
        }
    }

    private fun work(status:String, action:()->String) {
        select.isEnabled = false
        ask.isEnabled = false
        output.text = status
        worker.execute {
            val answer = try { action() } catch(e:Exception) {
                "안내 02 · 저장 공간과 파일을 확인하고 다시 시도하세요."
            } catch(e:LinkageError) {
                "안내 03 · 이 기기에서 인공지능을 시작하지 못했습니다."
            }
            runOnUiThread {
                if(!isDestroyed) {
                    output.text = answer
                    select.isEnabled = true
                    refresh()
                }
            }
        }
    }
    override fun onDestroy() {
        speech?.destroy();tts?.shutdown()
        worker.execute { engine?.close(); engine = null }
        worker.shutdown()
        super.onDestroy()
    }
}

class HelpActivity : Activity() {
    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48,140,48,120)
        }
        val ready = if(intent.getBooleanExtra("ready",false)) "파일 등록 완료" else "파일 선택 전"
        page.addView(TextView(this).apply {
            textSize = 18f
            text = """채비서 한국어 1.1.0
$ready

이 도움말은 캡처할 수 있습니다.
대화 내용은 여기에 표시되지 않습니다.

파일을 고를 때
Downloads → 다운로드
Recent → 최근 파일
Open → 열기
Select → 선택
Cancel → 취소

업무 추가 → 날짜 선택 → 업무 목록에서 완료 처리
내 기억에서 이름과 말투를 지정하세요.

① 파일 선택 버튼이 보이는 경우에만 다운로드에서 Qwen으로 시작하는 .litertlm 파일을 선택하세요.
② 예시 질문 넣기를 누르세요.
채비서에게 물어보기를 누르세요.

문제가 생기면 대화 화면의 안내 번호만 알려 주세요.
01 파일 불일치
02 파일 읽기 또는 실행 오류
03 기기 호환 오류
04 한국어 응답 실패"""
        })
        page.addView(Button(this).apply { text = "채비서로 돌아가기"; setOnClickListener { finish() } })
        setContentView(ScrollView(this).apply { addView(page) })
    }
}
