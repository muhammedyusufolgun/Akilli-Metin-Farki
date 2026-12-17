package com.olgun.metinfarki

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.text.Editable
import android.text.InputFilter
import android.text.SpannableStringBuilder
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.*
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.Executors
import java.util.concurrent.Future

class MainActivity : Activity() {
    private val bg=Color.rgb(248,250,252)
    private val blue=Color.rgb(2,132,199)
    private val navy=Color.rgb(15,23,42)
    private val muted=Color.rgb(71,85,105)
    private val border=Color.rgb(226,232,240)
    private val handler=Handler(Looper.getMainLooper())
    private val compute=Executors.newSingleThreadExecutor()
    private val io=Executors.newSingleThreadExecutor()
    private var task: Future<*>?=null
    private var serial=0
    private var pending: Runnable?=null
    private lateinit var old: EditText
    private lateinit var new: EditText
    private lateinit var level: Spinner
    private lateinit var ignoreCase: CheckBox
    private lateinit var ignoreSpace: CheckBox
    private lateinit var ignorePunct: CheckBox
    private lateinit var auto: CheckBox
    private lateinit var summary: TextView
    private lateinit var status: TextView
    private lateinit var oldCount: TextView
    private lateinit var newCount: TextView
    private lateinit var prev: TextView
    private lateinit var next: TextView
    private lateinit var position: TextView
    private lateinit var compare: TextView
    private lateinit var save: TextView
    private lateinit var export: TextView
    private lateinit var resultContainer: LinearLayout
    private lateinit var resultScroll: ScrollView
    private lateinit var outer: ScrollView
    private lateinit var history: History
    private var result: Result?=null
    private var resultOptions=Options()
    private var sideBySide=false
    private var changeIndex=-1
    private val targets=mutableListOf<Pair<TextView,Int>>()
    private var targetUriSide=0
    private var exportRequest: Triple<Result,Options,String>?=null
    private var suppress=false
    private var loading=false
    private fun dp(n: Int)= (n*resources.displayMetrics.density+0.5f).toInt()
    private fun shape(fill: Int=Color.WHITE, stroke: Int=border, corner: Int=8)=GradientDrawable().apply {
        setColor(fill); cornerRadius=dp(corner).toFloat();setStroke(dp(1),stroke)
    }
    private fun column()=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
    private fun row()=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL }
    private fun label(s: String,size: Float=14f,color: Int=navy,bold: Boolean=false)=TextView(this).apply {
        text=s;textSize=size;setTextColor(color)
        if(bold) setTypeface(typeface,Typeface.BOLD)
    }
    private fun button(s: String, primary: Boolean=false, action: ()->Unit)=label(s,13f,if(primary) Color.WHITE else blue,true).apply {
        gravity=Gravity.CENTER; minHeight=dp(44);setPadding(dp(9),dp(6),dp(9),dp(6))
        background=shape(if(primary) blue else Color.WHITE,if(primary) blue else border)
        isClickable=true;isFocusable=true;setOnClickListener{action()}
    }
    private fun LinearLayout.put(v: View, height: Int=ViewGroup.LayoutParams.WRAP_CONTENT, top: Int=0) {
        addView(v,LinearLayout.LayoutParams(-1,if(height<0) height else dp(height)).apply { topMargin=dp(top) })
    }
    private fun LinearLayout.weight(v: View, margin: Int=0) {
        addView(v,LinearLayout.LayoutParams(0,-2,1f).apply { marginStart=dp(margin) })
    }
    private fun card()=column().apply { background=shape();setPadding(dp(12),dp(12),dp(12),dp(12)) }
    private fun check(s: String)=CheckBox(this).apply { text=s;setTextColor(navy);textSize=13f;minHeight=dp(38) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PDFBoxResourceLoader.init(applicationContext)
        history=History(this)
        // Suppress sensitive input snapshots in the system overview and screenshot captures.
        window.setFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE, android.view.WindowManager.LayoutParams.FLAG_SECURE)
        if(android.os.Build.VERSION.SDK_INT>=30) window.setDecorFitsSystemWindows(false)
        val root=column().apply { setBackgroundColor(bg);setPadding(dp(14),dp(10),dp(14),dp(8)) }
        if(android.os.Build.VERSION.SDK_INT>=30) root.setOnApplyWindowInsetsListener { v,insets ->
            val found=insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
            v.setPadding(dp(14)+found.left,dp(10)+found.top,dp(14)+found.right,dp(8)+found.bottom);insets
        }
        val header=card()
        val mark=row()
        mark.addView(ImageView(this).apply { setImageResource(com.olgun.metinfarki.R.drawable.ic_app) },LinearLayout.LayoutParams(dp(44),dp(44)))
        val headings=column()
        headings.put(label("Akıllı Metin Farkı",20f,navy,true))
        headings.put(label("Metin Fark Renklendir",12f,muted))
        mark.addView(headings,LinearLayout.LayoutParams(0,-2,1f).apply { marginStart=dp(10) })
        mark.addView(button("Geçmiş"){ showHistory() },LinearLayout.LayoutParams(-2,-2))
        header.put(mark)
        root.put(header)
        outer=ScrollView(this).apply { isFillViewport=false; isVerticalScrollBarEnabled=false }
        root.addView(outer,LinearLayout.LayoutParams(-1,0,1f).apply { topMargin=dp(8) })
        val content=column()
        outer.addView(content)
        val privacy=label("● Çevrimdışı • Metinler cihazınızda kalır",12f,Color.rgb(22,101,52),true)
        content.put(privacy)
        old=inputCard(content,"Orijinal metin",0)
        new=inputCard(content,"Yeni metin",1)
        val controls=card()
        val heading=row()
        heading.addView(label("Analiz düzeyi",14f,navy,true),LinearLayout.LayoutParams(0,-2,1f))
        level=Spinner(this).apply {
            adapter=ArrayAdapter(this@MainActivity,android.R.layout.simple_spinner_dropdown_item,Level.entries.map{it.label})
            contentDescription="Karşılaştırma düzeyi"
        }
        heading.addView(level)
        controls.put(heading)
        val checks=row()
        ignoreCase=check("Harf duyarsız")
        ignoreSpace=check("Boşlukları yok say")
        checks.weight(ignoreCase);checks.weight(ignoreSpace)
        controls.put(checks)
        val checks2=row()
        ignorePunct=check("Noktalama yok say")
        auto=check("Anlık analiz").apply { isChecked=true }
        checks2.weight(ignorePunct);checks2.weight(auto);controls.put(checks2)
        val actions=row()
        compare=button("Karşılaştır",true){ hideKeyboard(); compareNow(true) }
        actions.weight(compare);actions.weight(button("Yer değiştir"){ swap() },6)
        actions.weight(button("Temizle"){ clearAll() },6)
        controls.put(actions,top=6)
        content.put(controls,top=10)
        val resultCard=card()
        resultCard.put(label("Karşılaştırma sonucu",17f,navy,true))
        summary=label("İki metni girin veya belge seçin.",14f,muted)
        resultCard.put(summary,top=7)
        for (group in listOf(listOf(Kind.ADD,Kind.DELETE,Kind.CHANGE),listOf(Kind.MOVE,Kind.SAME))) {
            val legend=row()
            for (k in group) {
                val item=label(k.label,11f,ReportStyle.fg(k),true).apply {
                    gravity=Gravity.CENTER; background=shape(ReportStyle.bg(k),ReportStyle.bg(k),5);setPadding(dp(4),dp(6),dp(4),dp(6))
                }
                legend.weight(item,if(k==group.first())0 else 5)
            }
            resultCard.put(legend,top=5)
        }
        val modes=row()
        val merged=button("Birleştirilmiş"){sideBySide=false; renderResult()}
        val parallel=button("Yan yana"){sideBySide=true;renderResult()}
        modes.weight(merged);modes.weight(parallel,6);resultCard.put(modes,top=8)
        val nav=row()
        prev=button("‹ Önceki"){ move(-1) }
        next=button("Sonraki ›"){ move(1) }
        position=label("0 / 0",13f,muted,true).apply{gravity=Gravity.CENTER}
        nav.weight(prev);nav.weight(position);nav.weight(next);resultCard.put(nav,top=6)
        resultScroll=ScrollView(this).apply { isFillViewport=true; background=shape(bg,border); isNestedScrollingEnabled=true }
        resultContainer=row().apply { gravity=Gravity.TOP;setPadding(dp(9),dp(9),dp(9),dp(9)) }
        resultScroll.addView(resultContainer,ViewGroup.LayoutParams(-1,-2))
        resultCard.put(resultScroll,height=300,top=8)
        val report=row()
        save=button("Geçmişe kaydet"){ saveHistory() }
        export=button("Dışarı aktar",true){ chooseExport() }
        report.weight(save);report.weight(export,6);resultCard.put(report,top=8)
        status=label("",12f,muted)
        resultCard.put(status,top=6)
        content.put(resultCard,top=10)
        root.put(label("Muhammed Yusuf OLGUN",11f,muted).apply{gravity=Gravity.CENTER},top=5)
        setContentView(root)
        val watcher=object: TextWatcher {
            override fun beforeTextChanged(s: CharSequence?,start: Int,count: Int,after: Int){}
            override fun onTextChanged(s: CharSequence?,start: Int,before: Int,count: Int){ if(!suppress) changed() }
            override fun afterTextChanged(s: Editable?){}
        }
        old.addTextChangedListener(watcher);new.addTextChangedListener(watcher)
        level.onItemSelectedListener=object: AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?,v: View?,i: Int,id: Long){ if(!suppress) changed() }
            override fun onNothingSelected(p: AdapterView<*>?){}
        }
        listOf(ignoreCase,ignoreSpace,ignorePunct,auto).forEach { it.setOnCheckedChangeListener { _,_->if(!suppress) changed() } }
        changed()
    }
    private fun inputCard(parent: LinearLayout,title: String,which: Int): EditText {
        val card=card()
        val bar=row()
        bar.addView(label(title,16f,navy,true),LinearLayout.LayoutParams(0,-2,1f))
        val count=label("0 karakter",11f,muted)
        bar.addView(count)
        if(which==0) oldCount=count else newCount=count
        card.put(bar)
        val field=EditText(this).apply {
            hint="Metin yazın veya yapıştırın…"
            setTextColor(navy);setHintTextColor(muted);textSize=14f
            gravity=Gravity.TOP or Gravity.START
            inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions=EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            filters=arrayOf(InputFilter.LengthFilter(DiffEngine.MAX_TEXT))
            isSaveEnabled=false
            setPadding(dp(10),dp(9),dp(10),dp(9))
            background=shape(bg,border)
            overScrollMode=View.OVER_SCROLL_IF_CONTENT_SCROLLS
            setOnTouchListener { v,event ->
                if(v.canScrollVertically(1)||v.canScrollVertically(-1)) {
                    if(event.actionMasked==android.view.MotionEvent.ACTION_DOWN) v.parent.requestDisallowInterceptTouchEvent(true)
                    if(event.actionMasked==android.view.MotionEvent.ACTION_UP||event.actionMasked==android.view.MotionEvent.ACTION_CANCEL) v.parent.requestDisallowInterceptTouchEvent(false)
                };false
            }
        }
        card.put(field,height=116,top=7)
        val buttons=row()
        buttons.weight(button("Dosyadan al"){pick(which)})
        buttons.weight(button("Yapıştır"){ paste(field) },6)
        buttons.weight(button("Sil"){field.text.clear()},6)
        card.put(buttons,top=6)
        parent.put(card,top=8)
        return field
    }
    private fun options()=Options(Level.entries[level.selectedItemPosition.coerceIn(0,Level.entries.lastIndex)],ignoreCase.isChecked,ignoreSpace.isChecked,ignorePunct.isChecked)
    private fun updateEnabled() {
        val ready=result!=null && !loading
        listOf(save,export).forEach { it.isEnabled=ready;it.alpha=if(ready)1f else 0.45f }
        prev.isEnabled=targets.isNotEmpty();next.isEnabled=targets.isNotEmpty()
        prev.alpha=if(prev.isEnabled)1f else .45f;next.alpha=if(next.isEnabled)1f else .45f
    }
    private fun changed() {
        oldCount.text="${old.length()} karakter";newCount.text="${new.length()} karakter"
        serial++;task?.cancel(true);pending?.let{handler.removeCallbacks(it)}
        result=null;loading=false
        renderResult()
        if(old.length()==0 && new.length()==0) { status.text="Metinler boş.";return }
        status.text=if(auto.isChecked) "Analiz bekleniyor…" else "Karşılaştırmaya hazır."
        if(auto.isChecked) { pending=Runnable{compareNow(false)};handler.postDelayed(pending!!,350) }
    }
    private fun compareNow(scroll: Boolean) {
        pending?.let{handler.removeCallbacks(it)}
        task?.cancel(true)
        val a=old.text.toString();val b=new.text.toString()
        if(a.isEmpty()&&b.isEmpty()){toast("En az bir metin girin.");return}
        val o=options(); val version=++serial
        loading=true;result=null;renderResult();status.text="Karşılaştırılıyor…"
        task=compute.submit {
            try {
                val answer=DiffEngine.compare(a,b,o)
                handler.post {
                    if(version!=serial||isFinishing||isDestroyed) return@post
                    result=answer;resultOptions=o;loading=false;renderResult()
                    status.text=if(answer.approximate)"Büyük metin: yaklaşık eşleştirme; fark blokları daha geniş olabilir." else
                        if(answer.changes.isEmpty())"Seçili ayarlara göre fark bulunmadı." else "Farklar hazır • Oklarla değişiklikler arasında gezinin."
                    if(scroll) outer.post { outer.smoothScrollTo(0,(resultScroll.parent as View).top) }
                }
            }catch(e:Exception){ handler.post{if(version==serial&&!isDestroyed){loading=false;status.text=e.message?:"Analiz başarısız.";updateEnabled()}} }
        }
    }
    private fun resultText()=label("",14f,muted).apply {
        setTextIsSelectable(true);setLineSpacing(dp(3).toFloat(),1f);setHorizontallyScrolling(false)
    }
    private fun renderResult() {
        resultContainer.removeAllViews();targets.clear();changeIndex=-1
        val r=result
        if(r==null) {
            summary.text=if(loading)"Analiz yapılıyor…" else "İki metni karşılaştırın."
            resultContainer.addView(label(if(loading)"Karşılaştırma hazırlanıyor…" else "Sonuç burada görüntülenecek.",14f,muted))
        } else {
            summary.text=ReportStyle.summary(r)
            if(sideBySide) {
                val left=resultText(); val right=resultText()
                val a=SpannableStringBuilder("ORİJİNAL\n\n"); val b=SpannableStringBuilder("YENİ\n\n")
                for(c in r.chunks) {
                    if(c.kind!=Kind.SAME) targets.add(if(c.old.isNotEmpty()) left to a.length else right to b.length)
                    ReportStyle.append(a,c.old,c.kind,true)
                    ReportStyle.append(b,c.new,c.kind,false)
                }
                left.text=a;right.text=b
                resultContainer.weight(left);resultContainer.weight(right,10)
            } else {
                val text=resultText();val value=SpannableStringBuilder()
                r.chunks.forEach { c ->
                    if(c.kind!=Kind.SAME) targets.add(text to value.length)
                    if(c.kind==Kind.SAME) ReportStyle.append(value,c.new,c.kind)
                    else {
                        if(c.old.isNotEmpty()) ReportStyle.append(value,c.old,c.kind,true)
                        if(c.old.isNotEmpty()&&c.new.isNotEmpty()) value.append("  →  ")
                        if(c.new.isNotEmpty()) ReportStyle.append(value,c.new,c.kind)
                    }
                }
                text.text=value
                resultContainer.addView(text,LinearLayout.LayoutParams(-1,-2))
            }
        }
        position.text="0 / ${targets.size}";resultScroll.scrollTo(0,0);updateEnabled()
    }
    private fun move(delta: Int) {
        if(targets.isEmpty()) return
        changeIndex=if(changeIndex<0) {if(delta>0)0 else targets.lastIndex} else (changeIndex+delta+targets.size)%targets.size
        position.text="${changeIndex+1} / ${targets.size}"
        val (view,offset)=targets[changeIndex]
        view.post {
            val layout=view.layout?:return@post
            resultScroll.smoothScrollTo(0,(view.top+layout.getLineTop(layout.getLineForOffset(offset.coerceIn(0,view.text.length)))-dp(12)).coerceAtLeast(0))
        }
    }
    private fun hideKeyboard() {
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(old.windowToken,0)
        old.clearFocus();new.clearFocus()
    }
    private fun toast(s: String)=Toast.makeText(this,s,Toast.LENGTH_LONG).show()
    private fun paste(field: EditText) {
        val clipboard=getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        val clip=clipboard.primaryClip
        val text=clip?.takeIf{it.itemCount>0}?.getItemAt(0)?.text
        if(text==null){toast("Panoda düz metin bulunamadı.");return}
        val start=field.selectionStart.coerceAtLeast(0);val end=field.selectionEnd.coerceAtLeast(0)
        if(field.length()-kotlin.math.abs(end-start)+text.length>DiffEngine.MAX_TEXT){toast("250.000 karakter sınırı aşılıyor.");return}
        field.text.replace(minOf(start,end),maxOf(start,end),text)
    }
    private fun swap() {
        val a=old.text.toString();val b=new.text.toString()
        suppress=true;old.setText(b);new.setText(a);suppress=false;changed()
    }
    private fun clearAll() {
        AlertDialog.Builder(this).setTitle("Metinleri temizle?").setMessage("Mevcut iki metin ve karşılaştırma sonucu silinecek. Kaydedilen geçmiş etkilenmez.")
            .setNegativeButton("Vazgeç",null).setPositiveButton("Temizle"){_,_->suppress=true;old.text.clear();new.text.clear();suppress=false;changed()}.show()
    }
    private fun pick(which: Int) {
        targetUriSide=which
        val i=Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE);type="*/*"
            putExtra(Intent.EXTRA_MIME_TYPES,arrayOf("text/*","application/pdf","application/vnd.openxmlformats-officedocument.wordprocessingml.document","application/octet-stream"))
        }
        try{startActivityForResult(i,10)}catch(e:Exception){toast("Dosya seçici açılamadı.")}
    }
    private fun name(uri: Uri): String {
        return contentResolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use { c ->
            if(c.moveToFirst()) c.getString(0) else "dosya"
        } ?: "dosya"
    }
    private fun chooseExport() {
        val r=result?:return
        val kinds=arrayOf("Renkli PDF (.pdf)","Word (.docx)","Excel (.xlsx)")
        AlertDialog.Builder(this).setTitle("Rapor dışarı aktar").setItems(kinds){_,which->
            val ext=listOf("pdf","docx","xlsx")[which]
            val mime=listOf("application/pdf","application/vnd.openxmlformats-officedocument.wordprocessingml.document","application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")[which]
            exportRequest=Triple(r,resultOptions,ext)
            try { startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE);type=mime;putExtra(Intent.EXTRA_TITLE,"Metin-Fark-Raporu.$ext")
            },11) } catch(e:Exception){exportRequest=null;toast("Dosya oluşturucu açılamadı.")}
        }.show()
    }
    @Deprecated("Uses platform document picker")
    override fun onActivityResult(requestCode: Int,resultCode: Int,data: Intent?) {
        super.onActivityResult(requestCode,resultCode,data)
        if(resultCode!=RESULT_OK||data?.data==null){if(requestCode==11)exportRequest=null;return}
        val uri=data.data!!
        if(requestCode==10) {
            val field=if(targetUriSide==0)old else new
            toast("Belge okunuyor…")
            io.submit {
                try {
                    val s=contentResolver.openInputStream(uri)?.use {Documents.readDocument(it,name(uri))}?:error("Dosya açılamadı.")
                    handler.post{if(!isDestroyed){field.setText(s);toast("Belge aktarıldı.")}}
                }catch(e:Exception){handler.post{if(!isDestroyed)toast(e.message?:"Dosya okunamadı.")}}
            }
        } else if(requestCode==11) {
            val (r,o,ext)=exportRequest?:return
            exportRequest=null
            toast("Rapor hazırlanıyor…")
            io.submit {
                try{
                    contentResolver.openOutputStream(uri,"w")?.use { out ->
                        when(ext){"pdf"->Documents.writePdf(out,r,o);"docx"->Documents.writeWord(out,r,o);else->Documents.writeExcel(out,r,o)}
                    }?:error("Dosya oluşturulamadı.")
                    handler.post{if(!isDestroyed)toast("Rapor kaydedildi.")}
                }catch(e:Exception){handler.post{if(!isDestroyed)toast(e.message?:"Rapor yazılamadı.")}}
            }
        }
    }
    private fun saveHistory() {
        if(result==null)return
        val item=HistoryItem(System.currentTimeMillis(),old.text.toString(),new.text.toString(),resultOptions)
        AlertDialog.Builder(this).setTitle("Geçmişe kaydet").setMessage("İki metin bu cihazda şifreli olarak saklanır. Son 15 kayıt tutulur.")
            .setNegativeButton("Vazgeç",null).setPositiveButton("Kaydet"){_,_->io.submit{
                try{history.save(item);handler.post{if(!isDestroyed)toast("Geçmişe kaydedildi.")}}
                catch(e:Exception){handler.post{if(!isDestroyed)toast("Geçmiş kaydedilemedi.")}}
            }}.show()
    }
    private fun showHistory() {
        io.submit {
            try{
                val entries=history.read()
                handler.post {
                    if(isDestroyed)return@post
                    val builder=AlertDialog.Builder(this).setTitle("Karşılaştırma geçmişi")
                    if(entries.isEmpty())builder.setMessage("Kaydedilmiş karşılaştırma yok.")
                    else builder.setItems(entries.map{DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(Date(it.date))+" • "+it.options.level.label+" • "+it.old.length+"/"+it.new.length+" karakter"}.toTypedArray()){_,index->
                        val item=entries[index]
                        suppress=true;old.setText(item.old);new.setText(item.new);level.setSelection(item.options.level.ordinal)
                        ignoreCase.isChecked=item.options.ignoreCase;ignoreSpace.isChecked=item.options.ignoreSpace;ignorePunct.isChecked=item.options.ignorePunctuation
                        suppress=false;changed();compareNow(false)
                    }
                    builder.setNegativeButton("Kapat",null).setNeutralButton("Tümünü sil"){_,_->confirmHistoryClear()}.show()
                }
            }catch(e:Exception){handler.post{if(!isDestroyed)AlertDialog.Builder(this).setTitle("Geçmiş açılamadı").setMessage("Şifreli kayıtlar okunamıyor. İsterseniz tümünü silebilirsiniz.").setNegativeButton("Kapat",null).setPositiveButton("Sil"){_,_->confirmHistoryClear()}.show()}}
        }
    }
    private fun confirmHistoryClear() {
        AlertDialog.Builder(this).setTitle("Tüm geçmişi sil?").setMessage("Bu işlem geri alınamaz.").setNegativeButton("Vazgeç",null)
            .setPositiveButton("Sil"){_,_->io.submit{try{history.clear();handler.post{if(!isDestroyed)toast("Geçmiş silindi.")}}catch(e:Exception){handler.post{if(!isDestroyed)toast("Geçmiş silinemedi.")}}}}.show()
    }
    override fun onDestroy() {
        pending?.let{handler.removeCallbacks(it)}
        serial++;task?.cancel(true);compute.shutdownNow();io.shutdown()
        super.onDestroy()
    }
}
