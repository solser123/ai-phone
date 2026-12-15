package kr.chae.korean

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collect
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
    private var rooms=arrayOf("개인","현장","사업","경제")
    private var room="개인"
    private val history by lazy { TextView(this).apply { textSize=16f;setPadding(16,24,16,24);setBackgroundColor(0xffe9f3ef.toInt());setTextColor(0xff12392e.toInt()) } }
    private var speech:SpeechRecognizer?=null
    private var tts:TextToSpeech?=null
    private var unlocked=false
    private var prompting=false
    private fun showHistory(){
        brief.text=top()+if(rates.isBlank()) "" else "\n"+rates
        if(page==2) transcript()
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
                    try{db=vault.load();db.optJSONArray("categories")?.let{a->rooms=Array(a.length()){a.getString(it)}};showHistory();unlocked=true;jump(page);window.decorView.visibility=0}
                    catch(e:Exception){toast("기억을 열 수 없습니다. 앱 데이터를 지우지 마세요.");finish()}
                }
                override fun onAuthenticationError(code:Int,msg:CharSequence){toast("기기 잠금 인증이 필요합니다.");finish()}
            })
    }
    override fun onStop(){
        serial++;stop("화면 잠금으로 중지");voice.text="마이크 꺼짐";meter.progress=0
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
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
            else t.speak(db.optString(room).substringAfterLast("채비서 · ").take(3900),0,null,"reply")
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
        val pkg="kr.chae.connect.lab"
        if(packageManager.checkSignatures(packageName,pkg)!=0){toast("같은 서명의 채비서 공개정보 앱을 먼저 설치하세요.");return}
        try{startActivityForResult(Intent().setClassName(pkg,"kr.chae.connect.Rates"),51)}
        catch(e:Exception){toast("공개정보 앱을 열 수 없습니다.")}
    }
    private fun development(){
        val choices=arrayOf("한국어 응답 개선","음성 인식 오류 점검","업무 추천 개선","오프라인 속도 개선","대화 화면 개선","새 기능 협의","회귀 테스트 및 코드 검토")
        AlertDialog.Builder(this).setTitle("개발 요청 · 항목 선택").setItems(choices){_,n->
            val spec="CHAE Android 1.6.0 · DEV-"+(n+1)+" · "+choices[n]+"\n첨부된 소스 또는 CHAE 프로젝트 기준으로 작업해 주세요. 가상 데이터로 재현하고 변경 내용과 테스트 결과를 보고해 주세요. 저장 형식 호환, 본체 인터넷 차단, 기기 내 처리 원칙을 유지하고 스마트폰 제어는 제외하세요."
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
    private val ink=0xff123143.toInt()
    private val mint=0xff8cebc6.toInt()
    private fun dp(n:Int)=(n*resources.displayMetrics.density).toInt()
    private fun tile(v:android.view.View,color:Int){
        v.background=android.graphics.drawable.GradientDrawable().apply{setColor(color);cornerRadius=dp(17).toFloat()}
        v.setPadding(dp(12),dp(12),dp(12),dp(12))
    }
    private fun label(s:String,size:Float=16f)=TextView(this).apply{text=s;textSize=size;setTextColor(ink)}
    private val voice by lazy{label("말하기를 누르면 시작합니다",20f)}
    private val heard by lazy{label("인식한 문장이 여기에 표시됩니다.")}
    private val meter by lazy{ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal)}
    private val timer by lazy{label("대기 중",14f)}
    private val privacy by lazy{label("")}
    private var page=0
    private lateinit var jump:(Int)->Unit
    private var mode=1
    private var limit=30
    private var serial=0
    private var turnId=0
    private var generating=false
    @Volatile private var abort=false
    @Volatile private var session:com.google.ai.edge.litertlm.Conversation?=null
    private fun stop(reason:String){
        if(!generating)return
        abort=true
        timer.text=reason
        runCatching{session?.cancelProcess()}
    }
    private fun listen(){
        jump(1)
        if(checkSelfPermission("android.permission.RECORD_AUDIO")!=0){voice.text="허용 후 말하기를 다시 눌러 주세요";requestPermissions(arrayOf("android.permission.RECORD_AUDIO"),7);return}
        if(!SpeechRecognizer.isOnDeviceRecognitionAvailable(this)){voice.text="기기 내 인식 미지원 · 키보드를 이용하세요";return}
        tts?.stop()
        val id=++serial
        speech?.destroy()
        voice.text="마이크 준비 중"
        heard.text="한국어 · 시작 신호를 기다려 주세요"
        try{
            speech=SpeechRecognizer.createOnDeviceSpeechRecognizer(this).apply{
                setRecognitionListener(object:RecognitionListener{
                    fun alive()=id==serial && unlocked
                    override fun onResults(b:Bundle){
                        if(!alive())return
                        val s=b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                        if(s.isNullOrBlank()){onError(7);return}
                        serial++;meter.progress=0;voice.text="인식 완료 · 문장을 확인하세요"
                        heard.text=s;input.setText(s)
                    }
                    override fun onError(n:Int){
                        if(!alive())return
                        serial++;meter.progress=0
                        voice.text=when(n){6,7->"말을 듣지 못했어요";8->"마이크 사용 중";9->"마이크 권한 필요";12,13->"한국어 오프라인 팩 필요";else->"인식 오류 $n"}
                        heard.text="말하기를 눌러 다시 시도하세요."
                    }
                    override fun onReadyForSpeech(b:Bundle?){if(alive()){voice.text="● 듣고 있어요";heard.text="지금 말씀하세요"}}
                    override fun onBeginningOfSpeech(){if(alive())voice.text="● 목소리 감지 중"}
                    override fun onRmsChanged(v:Float){if(alive())meter.progress=((v+2)*7).toInt().coerceIn(0,100)}
                    override fun onEndOfSpeech(){if(alive()){meter.progress=0;voice.text="문장으로 변환 중"}}
                    override fun onPartialResults(b:Bundle){if(alive())b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let{heard.text=it}}
                    override fun onBufferReceived(b:ByteArray?){}
                    override fun onEvent(n:Int,b:Bundle?){}
                })
                startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE,"ko-KR").putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,true).putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true))
            }
        }catch(e:Exception){voice.text="음성 인식을 시작하지 못했습니다"}
    }
    private var draft=""
    private var capture=true
    private val thread by lazy{LinearLayout(this).apply{orientation=1}}
    private val screen by lazy{ScrollView(this)}
    private fun bottom(){screen.post{screen.fullScroll(android.view.View.FOCUS_DOWN)}}
    private fun bubble(text:String,mine:Boolean){
        if(text.isBlank())return
        val line=LinearLayout(this).apply{gravity=if(mine)android.view.Gravity.END else android.view.Gravity.START}
        val value=label(text,16f).apply{
            maxWidth=(resources.displayMetrics.widthPixels*0.76).toInt()
            setLineSpacing(dp(3).toFloat(),1f)
            setTextIsSelectable(true)
        }
        tile(value,if(mine)0xffffe675.toInt() else -1)
        line.addView(value,LinearLayout.LayoutParams(-2,-2))
        thread.addView(line,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(10)})
    }
    private fun transcript(){
        thread.removeAllViews()
        val raw=db.optString(room).trim()
        if(raw.isEmpty() && draft.isEmpty())bubble("안녕하세요. $room 대화방입니다. 무엇을 도와드릴까요?",false)
        for(t in raw.split(Regex("(?m)(?=^(나|채비서) · )"))){
            if(t.isBlank())continue
            bubble(t.removePrefix("나 · ").removePrefix("채비서 · ").trim(),t.startsWith("나 · "))
        }
        if(draft.isNotEmpty())bubble(draft,true)
        bottom()
    }
    private fun dashboard(layout:LinearLayout,help:Button){
        val root=LinearLayout(this).apply{orientation=1}
        val nav=LinearLayout(this)
        val dock=LinearLayout(this).apply{orientation=1}
        root.addView(screen,LinearLayout.LayoutParams(-1,0,1f))
        root.addView(dock);root.addView(nav);screen.addView(layout)
        root.setOnApplyWindowInsetsListener{v,w->
            val i=w.getInsets(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.ime())
            v.setPadding(i.left,i.top,i.right,i.bottom);w
        }
        layout.setPadding(dp(15),dp(14),dp(15),dp(8))
        fun row(vararg views:android.view.View)=LinearLayout(this).apply{
            views.forEach{addView(it,LinearLayout.LayoutParams(0,-2,1f).apply{setMargins(4,0,4,0)})}
        }
        val tools=actions()
        val controls=tools.getChildAt(0) as LinearLayout
        val profile=controls.getChildAt(1);val erase=controls.getChildAt(2);controls.removeAllViews()
        val audio=tools.getChildAt(1) as LinearLayout
        val read=audio.getChildAt(1);audio.removeAllViews()
        val tasks=tools.getChildAt(2);tools.removeAllViews()
        val pref=getSharedPreferences("ui",0)
        mode=pref.getInt("mode",1);limit=pref.getInt("limit",60);capture=pref.getBoolean("capture",true)
        val lengths=arrayOf("빠르게","기본","자세히")
        val delay=listOf(15,30,60,120)
        fun applyCapture(){
            if(capture && page==2 && unlocked)window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            else window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        val halt=Button(this).apply{text="중지";setOnClickListener{stop("중지 요청")}}
        val send=LinearLayout(this).apply{
            gravity=android.view.Gravity.CENTER_VERTICAL
            addView(button("음성"){listen()})
            addView(input,LinearLayout.LayoutParams(0,-2,1f))
            addView(ask)
        }
        input.maxLines=4;input.hint="메시지 입력";ask.text="전송"
        val names=listOf("카테고리","대화","설정")
        names.forEachIndexed{i,n->nav.addView(button(n){jump(listOf(0,4,3)[i])},LinearLayout.LayoutParams(0,-2,1f))}
        fun style(v:android.view.View){
            if(v is Button){v.textSize=14f;v.minWidth=0;v.minimumWidth=0;v.setTextColor(ink);tile(v,if(v==ask)0xffffe675.toInt() else -1)}
            if(v is android.view.ViewGroup)for(i in 0 until v.childCount)style(v.getChildAt(i))
        }
        fun put(v:android.view.View){
            (v.parent as? android.view.ViewGroup)?.removeView(v)
            layout.addView(v,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(10)})
        }
        fun addRoom(){
            val e=EditText(this).apply{hint="예: 고성 현장";isSaveEnabled=false}
            secure(AlertDialog.Builder(this).setTitle("카테고리 추가").setView(e).setPositiveButton("추가"){_,_->
                val name=e.text.toString().trim()
                if(name.contains(":") || name.length !in 1..24 || name in rooms || name.contains('\n') || db.has(name) || name in listOf("tasks","profile","categories","ratesUse","historyUse","profileUse","tasksUse"))toast("중복되지 않는 이름을 24자 이내로 입력하세요.")
                else {rooms+=name;saveField("categories",org.json.JSONArray(rooms.toList()).toString());jump(0)}
            }.setNegativeButton("취소",null))
        }
        fun openRoom(name:String){
            room=name;draft="";output.text="";input.setText("");timer.text="";tts?.stop();jump(2)
        }
        tile(brief,ink);tile(voice,ink);voice.setTextColor(mint);tile(output,-1);tile(input,-1);tile(privacy,-1)
        output.addTextChangedListener(object:android.text.TextWatcher{
            override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){}
            override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){}
            override fun afterTextChanged(s:android.text.Editable?){output.visibility=if(s.isNullOrBlank())8 else 0;if(page==2)bottom()}
        })
        jump={n->
            if(page==1 && n!=1){serial++;speech?.cancel();meter.progress=0;voice.text="마이크 꺼짐"}
            page=n;applyCapture()
            layout.removeAllViews();dock.removeAllViews();(timer.parent as? android.view.ViewGroup)?.removeView(timer);(halt.parent as? android.view.ViewGroup)?.removeView(halt)
            if(n!=2)getSystemService(android.view.inputmethod.InputMethodManager::class.java).hideSoftInputFromWindow(input.windowToken,0)
            root.setBackgroundColor(if(n==2)0xffbbd1e2.toInt() else 0xfff4f7fa.toInt())
            when(n){
                0->{
                    put(label("채비서    /    오늘",24f));put(brief);put(tasks)
                    put(label("카테고리",20f))
                    rooms.toList().chunked(2).forEach{pair->put(row(*pair.map{name->button(name+"  ›"){openRoom(name)}}.toTypedArray()))}
                    put(button("＋ 카테고리 추가"){addRoom()})
                    put(button("업무 연결 현황 보기"){jump(5)})
                    if(!ready())put(button("처음 설정 · 모델 파일 선택"){jump(3)})
                }
                4->{
                    put(label("대화 내역",25f))
                    rooms.sortedByDescending{db.optLong("time:"+it)}.forEach{name->
                        val last=db.optString(name).trim().substringAfterLast("채비서 · ").replace('\n',' ').take(48)
                        put(button(name+"   ›\n"+last.ifBlank{"대화 시작"}){openRoom(name)}.apply{gravity=android.view.Gravity.START})
                    }
                }
                2->{
                    put(row(button("‹ 목록"){jump(4)},label(room,18f),read))
                    put(label(if(capture)"캡처 허용 · 공유 전에 개인정보를 가려 주세요" else "화면 캡처 보호 중",12f))
                    if(!ready()){put(guide);put(select)}
                    put(thread);put(output)
                    output.visibility=if(output.text.isBlank())8 else 0
                    val line=LinearLayout(this).apply{
                        addView(timer,LinearLayout.LayoutParams(0,-2,1f))
                        addView(halt)
                    }
                    dock.addView(line);dock.addView(send);transcript()
                }
                1->{
                    put(label("한국어 음성 입력",23f));put(voice);put(meter);put(heard)
                    put(row(button("다시 듣기"){listen()},button("완료"){speech?.stopListening()},button("닫기"){jump(2)}))
                    put(button("대화에서 확인 후 전송"){jump(2)})
                }
                5->{
                    put(label("업무 연결",24f));put(label("앱 내부 · 할 일 등록, 기한 정리, 완료 처리"))
                    put(label(if(packageManager.checkSignatures(packageName,"kr.chae.connect.lab")==0)"환율 · 같은 서명의 수집기 설치됨" else "환율 · 호환 수집기 필요"))
                    put(label("ChatGPT · 개발 요청만 공유 가능\n\n캘린더 · 미연결, 일정 초안 검토 후 저장 방식 예정\n\n사진·파일 · 미연결, 선택 자료만 읽는 방식 예정\n\n카카오톡 · 대화 읽기 및 자동 발송 없음"))
                    put(button("카테고리로"){jump(0)})
                }
                else->{
                    put(label("설정",25f));put(guide);put(select);put(output);put(profile)
                    put(button("대화 캡처  ·  "+if(capture)"허용" else "차단"){capture=!capture;pref.edit().putBoolean("capture",capture).apply();jump(3)})
                    put(button("답변 길이  ·  "+lengths[mode]){AlertDialog.Builder(this).setItems(lengths){_,i->mode=i;pref.edit().putInt("mode",i).apply();jump(3)}.show()})
                    put(button("대기 제한  ·  $limit 초"){AlertDialog.Builder(this).setItems(delay.map{"$it 초"}.toTypedArray()){_,i->limit=delay[i];pref.edit().putInt("limit",limit).apply();jump(3)}.show()})
                    put(button("업무 연결 현황"){jump(5)})
                    put(button("마이크 권한 설정"){startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:"+packageName)))})
                    put(button("답변에 사용할 정보"){
                        val keys=arrayOf("profileUse","historyUse","tasksUse","ratesUse")
                        val flags=BooleanArray(4){db.optString(keys[it],"1")=="1"}
                        AlertDialog.Builder(this).setMultiChoiceItems(arrayOf("내 기억","현재 방 대화","관련 업무","관련 환율"),flags){_,i,v->flags[i]=v}.setPositiveButton("적용"){_,_->keys.forEachIndexed{i,k->saveField(k,if(flags[i])"1" else "0")}}.show()
                    })
                    put(button("개발 요청"){development()});(erase as Button).text="$room 대화 삭제";put(erase);put(help)
                }
            }
            style(layout);style(nav);style(dock);tile(nav.getChildAt(when(n){0->0;3,5->2;else->1}),mint)
            if(n!=2)run{screen.scrollTo(0,0)}
        }
        jump(0);setContentView(root)
    }
    override fun onBackPressed(){if(generating){stop("중지 요청");return};when(page){2->jump(4);1->jump(2);0->super.onBackPressed();else->jump(0)}}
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
            text = "사용 도움말"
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
            text = "전송"
            isEnabled = ready()
            setOnClickListener {
                val message = input.text.toString().trim()
                val current=room
                fun use(k:String,v:String)=if(db.optString(k,"1")=="1")v else ""
                val context=listOf(
                    if(Regex("업무|오늘 할|일정|할 일|마감").containsMatchIn(message)) use("tasksUse",top().take(350)) else "",
                    if(message.contains("환율"))use("ratesUse",rates) else "",
                    use("profileUse",db.optString("profile").take(250)),
                    use("historyUse",db.optString(current).takeLast(if(mode==0)350 else 1000))
                ).filter{it.isNotBlank()}.joinToString("\n")
                if(message.isBlank()){input.error="질문을 입력하세요";return@setOnClickListener}
                draft=message
                transcript()
                val length=listOf("한 문장으로","세 문장 이내로","근거와 순서를 자세히")[mode]
                val start=android.os.SystemClock.elapsedRealtime()
                val bound=limit
                abort=false;generating=true;input.isEnabled=false;sample.isEnabled=false
                val turn=++turnId
                val tick=object:Runnable{
                    override fun run(){
                        if(turn!=turnId || !generating || abort || isDestroyed)return
                        val sec=(android.os.SystemClock.elapsedRealtime()-start)/1000
                        if(sec>=bound){stop("시간 제한 도달 · 중지 요청");return}
                        timer.text="처리 중 · $sec / $bound 초"
                        timer.postDelayed(this,500)
                    }
                }
                tick.run()
                work("답변 준비 중…") {
                    val active = engine ?: Engine(EngineConfig(modelPath = model.absolutePath)).also {
                        try { it.initialize() } catch(t:Throwable) { it.close(); throw t }
                        engine = it
                    }
                    if(abort)return@work "중지됨"
                    val buf=StringBuilder()
                    var first=0L
                    active.createConversation().use { chat->
                        session=chat
                        try{
                            runBlocking {
                                chat.sendMessageAsync("당신은 채비서입니다. 한국어로만 $length 답하세요. 일상 대화에는 자연스럽게 대답하고 질문과 관련 없는 업무는 언급하지 마세요. 모르는 내용은 지어내지 마세요.\n이전 대화와 참고 자료:\n$context\n질문: $message").collect{chunk->
                                    if(abort)throw CancellationException()
                                    buf.append(chunk.toString())
                                    if(first==0L)first=android.os.SystemClock.elapsedRealtime()-start
                                    val part=buf.toString()
                                    runOnUiThread{if(!abort && !isDestroyed)output.text=part}
                                }
                            }
                        }finally{session=null}
                    }
                    if(abort)return@work "중지됨"
                    var response=buf.toString().trim()
                    if(!abort && response.any{it in 'a'..'z' || it in 'A'..'Z'} && response.none{it in '가'..'힣'}){
                        active.createConversation().use { retry->
                            session=retry
                            try{ if(!abort) response=retry.sendMessage("다음 문장을 한국어로 번역해 주세요. 번역만 출력하세요.\n"+response.take(800)).toString().trim() }
                            finally{session=null}
                        }
                    }
                    if(response.isEmpty())return@work "응답 없음 · 다시 시도하세요"
                    runOnUiThread{timer.removeCallbacks(tick);timer.text="첫 응답 ${first}ms"}
                    runOnUiThread {
                        if(!isDestroyed && !abort){
                            draft=""
                            db.put("time:"+current,System.currentTimeMillis())
                            saveField(current,(db.optString(current)+"\n나 · "+message+"\n채비서 · "+response+"\n").takeLast(12000))
                            input.setText("")
                        }
                    }
                    ""
                }
            }
        }
        sample = Button(this).apply {
            text = "예시 질문 넣기"
            setOnClickListener { input.setText("채비서야, 한국어로 인사해 줘.") }
        }
        refresh()
        dashboard(layout,help)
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
                    if(generating && draft.isNotEmpty()){draft="";transcript()}
                    if(generating && abort)output.text="답변을 중지했습니다." else output.text=answer
                    if(generating && timer.text.startsWith("처리 중"))timer.text="처리 종료"
                    generating=false;abort=false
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
            text = """채비서 한국어 1.6.0
$ready

대화 캡처는 설정에서 변경할 수 있습니다.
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
