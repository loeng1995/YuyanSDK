package com.yuyan.imemodule.keyboard.container

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Paint
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import com.yuyan.imemodule.R
import com.yuyan.imemodule.adapter.ClipBoardAdapter
import com.yuyan.imemodule.application.CustomConstant
import com.yuyan.imemodule.data.theme.ThemeManager.activeTheme
import com.yuyan.imemodule.database.DataBaseKT
import com.yuyan.imemodule.database.entry.Clipboard
import com.yuyan.imemodule.libs.recyclerview.SwipeMenu
import com.yuyan.imemodule.libs.recyclerview.SwipeMenuBridge
import com.yuyan.imemodule.libs.recyclerview.SwipeMenuItem
import com.yuyan.imemodule.libs.recyclerview.SwipeRecyclerView
import com.yuyan.imemodule.prefs.AppPrefs
import com.yuyan.imemodule.prefs.behavior.ClipboardLayoutMode
import com.yuyan.imemodule.prefs.behavior.PopupMenuMode
import com.yuyan.imemodule.prefs.behavior.SkbMenuMode
import com.yuyan.imemodule.singleton.EnvironmentSingleton
import com.yuyan.imemodule.keyboard.InputView
import com.yuyan.imemodule.keyboard.KeyboardManager
import com.yuyan.imemodule.manager.layout.CustomGridLayoutManager
import com.yuyan.imemodule.singleton.EnvironmentSingleton.Companion.instance
import com.yuyan.imemodule.utils.PasteSyncUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import splitties.dimensions.dp
import splitties.views.textResource
import kotlin.math.ceil

/**
 * 粘贴板列表键盘容器
 *
 * 使用 RecyclerView 实现垂直 ListView 列表布局。
 */
@SuppressLint("ViewConstructor")
class ClipBoardContainer(context: Context, inputView: InputView) : BaseContainer(context, inputView) {
    private val mPaint : Paint = Paint() // 测量字符串长度
    private val mRVSymbolsView: SwipeRecyclerView = SwipeRecyclerView(context)
    private var mTVLable: TextView? = null
    private var itemMode:SkbMenuMode? = null
    private var mSyncButtonContainer: LinearLayout? = null
    private var mBtnUpload: TextView? = null
    private var mBtnDownload: TextView? = null
    
    init {
        mPaint.textSize = dp(22f)
        initView(context)
    }

    private fun initView(context: Context) {
        mTVLable = TextView(context).apply {
            textResource = R.string.clipboard_empty_ltip
            gravity = Gravity.CENTER
            setTextColor(activeTheme.keyTextColor)
            textSize = instance.candidateTextSize
        }
        
        // 创建同步按钮容器
        createSyncButtonContainer(context)
        
        // 创建一个垂直的 LinearLayout 来包含按钮和 RecyclerView，避免重叠
        val mainLayout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        }
        
        // 先添加按钮容器到 LinearLayout 顶部
        mSyncButtonContainer?.let {
            mainLayout.addView(it)
        }
        
        // 再添加 RecyclerView 到 LinearLayout 中（在按钮下方）
        mRVSymbolsView.setItemAnimator(null)
        val recyclerViewParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.MATCH_PARENT
        )
        mRVSymbolsView.layoutParams = recyclerViewParams
        mainLayout.addView(mRVSymbolsView)
        
        // 最后将整个 LinearLayout 添加到 ConstraintLayout 中
        this.addView(mainLayout)
    }
    
    /**
     * 创建同步按钮容器
     */
    private fun createSyncButtonContainer(context: Context) {
        mSyncButtonContainer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(6), dp(10), dp(6))
            visibility = View.GONE // 默认隐藏，启用功能后显示
        }
        
        // 上传按钮 - 使用系统默认样式，自动适配主题
        mBtnUpload = TextView(context).apply {
            text = "上传剪贴板"
            gravity = Gravity.CENTER
            setTextColor(activeTheme.keyTextColor)
            textSize = 14f
            setPadding(dp(15), dp(5), dp(15), dp(5))
            layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                weight = 1f
                marginStart = dp(5)
                marginEnd = dp(5)
            }
            setOnClickListener {
                onUploadClick(context)
            }
        }
        
        // 下载按钮 - 使用系统默认样式，自动适配主题
        mBtnDownload = TextView(context).apply {
            text = "下载剪贴板"
            gravity = Gravity.CENTER
            setTextColor(activeTheme.keyTextColor)
            textSize = 14f
            setPadding(dp(15), dp(5), dp(15), dp(5))
            layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                weight = 1f
                marginStart = dp(5)
                marginEnd = dp(5)
            }
            setOnClickListener {
                onDownloadClick(context)
            }
        }
        
        mSyncButtonContainer?.addView(mBtnUpload)
        mSyncButtonContainer?.addView(mBtnDownload)
    }
    
    /**
     * 上传按钮点击事件
     */
    private fun onUploadClick(context: Context) {
        val prefs = AppPrefs.getInstance()
        val url = prefs.clipboard.pasteSyncUrl.getValue()
        val apiKey = prefs.clipboard.pasteSyncApiKey.getValue()
        
        // 检查配置是否为空
        if (url.isBlank()) {
            Toast.makeText(context, "❌ 请先配置同步服务器地址", Toast.LENGTH_LONG).show()
            return
        }
        
        CoroutineScope(Dispatchers.Main).launch {
            mBtnUpload?.isEnabled = false
            mBtnUpload?.text = "上传中..."
            
            val result = PasteSyncUtils.uploadToServer(context, url, apiKey)
            
            if (result.success) {
                Toast.makeText(context, "✅ ${result.message} (${result.size} 字节)", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "❌ ${result.message}", Toast.LENGTH_LONG).show()
            }
            
            mBtnUpload?.isEnabled = true
            mBtnUpload?.text = "上传剪贴板"
        }
    }
    
    /**
     * 下载按钮点击事件
     */
    private fun onDownloadClick(context: Context) {
        val prefs = AppPrefs.getInstance()
        val url = prefs.clipboard.pasteSyncUrl.getValue()
        val apiKey = prefs.clipboard.pasteSyncApiKey.getValue()
        
        // 检查配置是否为空
        if (url.isBlank()) {
            Toast.makeText(context, "❌ 请先配置同步服务器地址", Toast.LENGTH_LONG).show()
            return
        }
        
        CoroutineScope(Dispatchers.Main).launch {
            mBtnDownload?.isEnabled = false
            mBtnDownload?.text = "下载中..."
            
            val result = PasteSyncUtils.downloadFromServer(context, url, apiKey)
            
            if (result.success && result.content.isNotEmpty()) {
                PasteSyncUtils.setClipboardContent(context, result.content)
                Toast.makeText(context, "✅ 已粘贴到剪贴板 (${result.content.length} 字节)", Toast.LENGTH_SHORT).show()
                // 刷新剪贴板列表
                showClipBoardView(itemMode ?: SkbMenuMode.ClipBoard)
            } else {
                Toast.makeText(context, "❌ ${result.message}", Toast.LENGTH_LONG).show()
            }
            
            mBtnDownload?.isEnabled = true
            mBtnDownload?.text = "下载剪贴板"
        }
    }

    /**
     * 显示候选词界面 , 点击候选词时执行
     */
    fun showClipBoardView(item: SkbMenuMode) {
        CustomConstant.lockClipBoardEnable = false
        itemMode = item
        
        // 检查是否启用云同步，显示同步按钮
        val prefs = AppPrefs.getInstance()
        val isSyncEnabled = prefs.internal.pasteSyncEnable.getValue()
        val hasValidConfig = prefs.internal.pasteSyncUrl.getValue().isNotBlank()
        
        // 只有启用云同步且有有效配置时才显示按钮
        mSyncButtonContainer?.visibility = if (isSyncEnabled && hasValidConfig) View.VISIBLE else View.GONE
        
        // 设置按钮文字
        mBtnUpload?.text = "上传剪贴板"
        mBtnDownload?.text = "下载剪贴板"
        
        mRVSymbolsView.setHasFixedSize(true)
        val copyContents : MutableList<Clipboard> =
            if(itemMode == SkbMenuMode.ClipBoard) {
                DataBaseKT.instance.clipboardDao().getAll().toMutableList()
            } else {
                DataBaseKT.instance.phraseDao().getAll().map { line -> Clipboard(line.content) }.toMutableList()
            }
        val manager =  when (AppPrefs.getInstance().clipboard.clipboardLayoutCompact.getValue()){
            ClipboardLayoutMode.ListView ->  LinearLayoutManager(context, LinearLayoutManager.VERTICAL, false)
            ClipboardLayoutMode.GridView -> CustomGridLayoutManager(context, 2)
            ClipboardLayoutMode.FlexboxView -> {
                calculateColumn(copyContents)
                CustomGridLayoutManager(context, 6).apply {
                    spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                        override fun getSpanSize(i: Int) = mHashMapSymbols[i] ?: 1
                    }
                }
            }
        }
        mRVSymbolsView.setLayoutManager(manager)
        val viewParent = mTVLable?.parent
        if (viewParent != null) {
            (viewParent as ViewGroup).removeView(mTVLable)
        }
        if(copyContents.isEmpty()){
            this.addView(mTVLable, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        }
        val adapter = ClipBoardAdapter(context, copyContents)
        mRVSymbolsView.setAdapter(null)
        mRVSymbolsView.setOnItemClickListener{ _: View?, position: Int ->
            inputView.responseLongKeyEvent(Pair(PopupMenuMode.Text, copyContents[position].content))
            if(!CustomConstant.lockClipBoardEnable)KeyboardManager.instance.switchKeyboard()
        }
        mRVSymbolsView.setSwipeMenuCreator{ _: SwipeMenu, rightMenu: SwipeMenu, position: Int ->
            val topItem = SwipeMenuItem(mContext).apply {
                setImage(if(itemMode == SkbMenuMode.ClipBoard) {
                    if(copyContents[position].isKeep == 1)R.drawable.ic_baseline_untop_circle_32 else R.drawable.ic_baseline_top_circle_32 }
                else R.drawable.ic_menu_edit)
                image.setTint(activeTheme.keyTextColor)
            }
            rightMenu.addMenuItem(topItem)
            val deleteItem = SwipeMenuItem(mContext).apply {
                setImage(R.drawable.ic_menu_delete)
                image.setTint(activeTheme.keyTextColor)
            }
            rightMenu.addMenuItem(deleteItem)
        }
        mRVSymbolsView.setOnItemMenuClickListener { menuBridge: SwipeMenuBridge, position: Int ->
            menuBridge.closeMenu()
            if(itemMode == SkbMenuMode.ClipBoard){
                if(menuBridge.position == 0) {
                    val data: Clipboard = copyContents[position]
                    data.isKeep = 1 - data.isKeep
                    DataBaseKT.instance.clipboardDao().update(data)
                    showClipBoardView(SkbMenuMode.ClipBoard)
                } else if(menuBridge.position == 1){
                    val data: Clipboard = copyContents.removeAt(position)
                    DataBaseKT.instance.clipboardDao().deleteByContent(data.content)
                    mRVSymbolsView.adapter?.notifyItemRemoved(position)
                }
            } else {
                val content = copyContents[position].content
                if(menuBridge.position == 0) {
                    inputView.onSettingsMenuClick(SkbMenuMode.AddPhrases, DataBaseKT.instance.phraseDao().queryByContent(content))
                } else if(menuBridge.position == 1){
                    DataBaseKT.instance.phraseDao().deleteByContent(content)
                    showClipBoardView(SkbMenuMode.Phrases)
                }
            }
        }
        mRVSymbolsView.setAdapter(adapter)
    }

    private val mHashMapSymbols = HashMap<Int, Int>() //候选词索引列数对应表
    private fun calculateColumn(data : MutableList<Clipboard>) {
        mHashMapSymbols.clear()
        val itemWidth = instance.skbWidth/6 - dp(10)
        var mCurrentColumn = 0
        val contents = data.map { it.content }
        contents.forEachIndexed { position, candidate ->
            var count = getSymbolsCount(candidate, itemWidth)
            var nextCount = 0
            if (contents.size > position + 1) {
                val nextCandidate = contents[position + 1]
                nextCount = getSymbolsCount(nextCandidate, itemWidth)
            }
            mCurrentColumn = if (mCurrentColumn + count + nextCount > 6) {
                count = 6 - mCurrentColumn
                0
            } else  (mCurrentColumn + count) % 6
            mHashMapSymbols[position] = count
        }
    }

    private fun getSymbolsCount(data: String, itemWidth:Int): Int {
        return if (!TextUtils.isEmpty(data)) ceil(mPaint.measureText(data).div(itemWidth)).toInt() else 0
    }
    fun getMenuMode():SkbMenuMode? {
       return itemMode
    }
}