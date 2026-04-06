package com.yuyan.imemodule.utils

import android.content.Context
import android.widget.Toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException

/**
 * PasteSync 云同步工具类
 */
object PasteSyncUtils {
    
    private val client = OkHttpClient()
    
    /**
     * 获取当前剪贴板内容
     */
    fun getClipboardContent(context: Context): String {
        val clipboardManager = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        val clip = clipboardManager.primaryClip
        return if (clip != null && clip.itemCount > 0) {
            clip.getItemAt(0).text?.toString() ?: ""
        } else {
            ""
        }
    }
    
    /**
     * 设置剪贴板内容
     */
    fun setClipboardContent(context: Context, content: String) {
        val clipboardManager = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        val clip = android.content.ClipData.newPlainText("PasteSync", content)
        clipboardManager.setPrimaryClip(clip)
    }
    
    /**
     * 上传剪贴板到服务器
     */
    suspend fun uploadToServer(context: Context, url: String, apiKey: String): UploadResult {
        return withContext(Dispatchers.IO) {
            try {
                val content = getClipboardContent(context)
                if (content.isEmpty()) {
                    UploadResult(false, "剪贴板为空", 0)
                } else {
                    val mediaType = "text/plain; charset=utf-8".toMediaType()
                    val body = content.toRequestBody(mediaType)
                    
                    val requestBuilder = Request.Builder()
                        .url(url)
                        .post(body)
                    
                    if (apiKey.isNotEmpty()) {
                        requestBuilder.addHeader("Authorization", "Bearer $apiKey")
                    }
                    
                    val request = requestBuilder.build()
                    
                    client.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) {
                            UploadResult(false, "上传失败：HTTP ${response.code}", 0)
                        } else {
                            val responseBody = response.body?.string()
                            val json = JSONObject(responseBody ?: "{}")
                            UploadResult(
                                success = true,
                                message = json.optString("message", "上传成功"),
                                size = json.optInt("size", content.length)
                            )
                        }
                    }
                }
            } catch (e: Exception) {
                UploadResult(false, e.message ?: "未知错误", 0)
            }
        }
    }
    
    /**
     * 从服务器下载剪贴板
     */
    suspend fun downloadFromServer(context: Context, url: String, apiKey: String): DownloadResult {
        return withContext(Dispatchers.IO) {
            try {
                val requestBuilder = Request.Builder()
                    .url(url)
                    .get()
                
                if (apiKey.isNotEmpty()) {
                    requestBuilder.addHeader("Authorization", "Bearer $apiKey")
                }
                
                val request = requestBuilder.build()
                
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        if (response.code == 404) {
                            DownloadResult(false, "服务器上没有内容", "")
                        } else {
                            DownloadResult(false, "下载失败：HTTP ${response.code}", "")
                        }
                    } else {
                        val responseBody = response.body?.string()
                        val json = JSONObject(responseBody ?: "{}")
                        
                        if (json.optBoolean("success", false)) {
                            val content = json.optString("content", "")
                            DownloadResult(true, "下载成功", content)
                        } else {
                            DownloadResult(false, "服务器返回失败", "")
                        }
                    }
                }
            } catch (e: Exception) {
                DownloadResult(false, e.message ?: "未知错误", "")
            }
        }
    }
    
    data class UploadResult(
        val success: Boolean,
        val message: String,
        val size: Int
    )
    
    data class DownloadResult(
        val success: Boolean,
        val message: String,
        val content: String
    )
}