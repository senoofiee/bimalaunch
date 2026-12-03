package com.ren42377.bimalaunch.ai.chat

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class ChatStorage(context: Context) {
    private val directory = File(context.noBackupFilesDir, "chat").apply { mkdirs() }
    private val stateFile = AtomicFile(File(directory, "state.json"))
    private val credentials = context.getSharedPreferences("credential_boxes", Context.MODE_PRIVATE)
    private val overlayPrefs = context.getSharedPreferences("bimalaunch_float_overlay", Context.MODE_PRIVATE)
    private val attachmentDirectory = File(directory, "attachments").apply { mkdirs() }
    private val mutableState = MutableStateFlow(loadInitialState())
    val state = mutableState.asStateFlow()

    fun isOverlayLeftSide(): Boolean = overlayPrefs.getBoolean(KEY_OVERLAY_LEFT_SIDE, false)

    fun setOverlayLeftSide(left: Boolean) {
        overlayPrefs.edit().putBoolean(KEY_OVERLAY_LEFT_SIDE, left).apply()
    }

    fun isFloatTutorialCompleted(): Boolean =
        overlayPrefs.getBoolean(KEY_FLOAT_TUTORIAL_COMPLETED, false)

    fun setFloatTutorialCompleted(completed: Boolean) {
        overlayPrefs.edit().putBoolean(KEY_FLOAT_TUTORIAL_COMPLETED, completed).apply()
    }

    private fun loadInitialState(): ChatState {
        val loaded = if (!stateFile.baseFile.exists()) {
            ChatState()
        } else {
            val raw = runCatching { stateFile.readFully().decodeToString() }.getOrNull()
            if (raw == null) ChatState() else parseOrMigrateChatState(raw)
        }
        val seeded = ensureDefaultOpenCodeProvider(loaded)
        if (seeded != loaded) {
            runCatching { writeStateBytes(seeded) }
        }
        return seeded
    }

    private fun writeStateBytes(next: ChatState) {
        val bytes = chatJson.encodeToString(ChatState.serializer(), next).encodeToByteArray()
        val output = stateFile.startWrite()
        try {
            output.write(bytes)
            stateFile.finishWrite(output)
        } catch (error: Exception) {
            stateFile.failWrite(output)
            throw error
        }
    }

    @Synchronized
    fun update(transform: (ChatState) -> ChatState) {
        val next = transform(mutableState.value)
        writeStateBytes(next)
        mutableState.value = next
    }

    fun saveProvider(provider: ProviderConfig, apiKey: String) {
        encryptAndStoreSecret(provider.id, apiKey)
        try {
            update { state -> state.copy(providers = state.providers + provider) }
        } catch (error: Exception) {
            credentials.edit().remove(provider.id).commit()
            throw error
        }
    }

    fun updateProvider(provider: ProviderConfig, newApiKey: String?) {
        val previousEncrypted = credentials.getString(provider.id, null)
        if (!newApiKey.isNullOrBlank()) {
            encryptAndStoreSecret(provider.id, newApiKey)
        } else {
            require(previousEncrypted != null) { "API key belum diatur." }
        }
        try {
            upsertProviderState(provider)
        } catch (error: Exception) {
            if (!newApiKey.isNullOrBlank()) {
                if (previousEncrypted != null) {
                    credentials.edit().putString(provider.id, previousEncrypted).commit()
                } else {
                    credentials.edit().remove(provider.id).commit()
                }
            }
            throw error
        }
    }

    fun saveOAuthProvider(provider: ProviderConfig, bundle: OAuthTokenBundle) {
        val boxKey = oauthBoxKey(provider.id)
        val encoded = chatJson.encodeToString(OAuthTokenBundle.serializer(), bundle)
        encryptAndStoreSecret(boxKey, encoded)
        try {
            upsertProviderState(provider)
        } catch (error: Exception) {
            credentials.edit().remove(boxKey).commit()
            throw error
        }
    }

    fun updateOAuthProvider(provider: ProviderConfig, newBundle: OAuthTokenBundle?) {
        val boxKey = oauthBoxKey(provider.id)
        val previousEncrypted = credentials.getString(boxKey, null)
        if (newBundle != null) {
            val encoded = chatJson.encodeToString(OAuthTokenBundle.serializer(), newBundle)
            encryptAndStoreSecret(boxKey, encoded)
        } else {
            require(previousEncrypted != null) { "Akun OAuth belum terhubung." }
        }
        try {
            upsertProviderState(provider)
        } catch (error: Exception) {
            if (newBundle != null) {
                if (previousEncrypted != null) {
                    credentials.edit().putString(boxKey, previousEncrypted).commit()
                } else {
                    credentials.edit().remove(boxKey).commit()
                }
            }
            throw error
        }
    }

    fun saveOAuthTokens(providerId: String, bundle: OAuthTokenBundle) {
        val boxKey = oauthBoxKey(providerId)
        val encoded = chatJson.encodeToString(OAuthTokenBundle.serializer(), bundle)
        encryptAndStoreSecret(boxKey, encoded)
    }

    fun saveNoAuthProvider(
        provider: ProviderConfig,
        optionalApiKey: String? = null,
        clearApiKey: Boolean = false
    ) {
        val previousEncrypted = credentials.getString(provider.id, null)
        when {
            !optionalApiKey.isNullOrBlank() -> encryptAndStoreSecret(provider.id, optionalApiKey)
            clearApiKey -> credentials.edit().remove(provider.id).commit()
        }
        try {
            upsertProviderState(provider)
        } catch (error: Exception) {
            if (!optionalApiKey.isNullOrBlank() || clearApiKey) {
                if (previousEncrypted != null) {
                    credentials.edit().putString(provider.id, previousEncrypted).commit()
                } else {
                    credentials.edit().remove(provider.id).commit()
                }
            }
            throw error
        }
    }

    private fun upsertProviderState(provider: ProviderConfig) {
        update { state ->
            val exists = state.providers.any { it.id == provider.id }
            val nextProviders = if (exists) {
                state.providers.map { if (it.id == provider.id) provider else it }
            } else {
                state.providers + provider
            }
            val nextConversations = state.conversations.map { thread ->
                if (thread.providerId != provider.id) {
                    thread
                } else {
                    val keptModel = provider.models.find { it.id == thread.modelId }
                        ?: provider.models.firstOrNull()
                    if (keptModel != null) {
                        thread.copy(
                            modelId = keptModel.id,
                            effort = keptModel.effectiveEffort(thread.effort)
                        )
                    } else {
                        thread
                    }
                }
            }
            state.copy(providers = nextProviders, conversations = nextConversations)
        }
    }

    fun deleteProvider(providerId: String) {
        update { state ->
            val remainingProviders = state.providers.filterNot { it.id == providerId }
            val remainingConversations = state.conversations.filterNot { it.providerId == providerId }
            val nextSelected = state.selectedId?.takeIf { id -> remainingConversations.any { it.id == id } }
                ?: remainingConversations.firstOrNull()?.id
            state.copy(
                providers = remainingProviders,
                conversations = remainingConversations,
                selectedId = nextSelected
            )
        }
        credentials.edit()
            .remove(providerId)
            .remove(oauthBoxKey(providerId))
            .apply()
    }

    fun hasApiKey(providerId: String): Boolean = !credentials.getString(providerId, null).isNullOrEmpty()

    fun hasOAuthTokens(providerId: String): Boolean =
        !credentials.getString(oauthBoxKey(providerId), null).isNullOrEmpty()

    fun hasCredentials(provider: ProviderConfig): Boolean = when (provider.protocol.authType) {
        ProviderAuthType.None -> true
        ProviderAuthType.ApiKey -> hasApiKey(provider.id)
        ProviderAuthType.OAuth -> hasOAuthTokens(provider.id)
    }

    fun apiKey(providerId: String): String =
        decryptSecret(providerId) ?: error("API key belum diatur.")

    fun apiKeyOrNull(providerId: String): String? = decryptSecret(providerId)

    fun oauthTokens(providerId: String): OAuthTokenBundle? {
        val raw = decryptSecret(oauthBoxKey(providerId)) ?: return null
        return runCatching { chatJson.decodeFromString<OAuthTokenBundle>(raw) }.getOrNull()
    }

    private fun decryptSecret(boxKey: String): String? {
        val encoded = credentials.getString(boxKey, null) ?: return null
        val boxed = java.util.Base64.getDecoder().decode(encoded)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, boxed.copyOfRange(0, 12)))
        cipher.updateAAD(boxKey.encodeToByteArray())
        return cipher.doFinal(boxed.copyOfRange(12, boxed.size)).decodeToString()
    }

    private fun encryptAndStoreSecret(boxKey: String, secret: String) {
        val trimmed = secret.trim()
        require(trimmed.isNotEmpty()) { "Kredensial tidak boleh kosong." }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        cipher.updateAAD(boxKey.encodeToByteArray())
        val ciphertext = cipher.iv + cipher.doFinal(trimmed.encodeToByteArray())
        check(
            credentials.edit()
                .putString(boxKey, java.util.Base64.getEncoder().encodeToString(ciphertext))
                .commit()
        )
    }

    private fun oauthBoxKey(providerId: String): String = "oauth_$providerId"

    @Synchronized
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore")
        store.load(null)
        val alias = "bimalaunch-provider-key-v1"
        return (store.getKey(alias, null) as? SecretKey) ?: KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore"
        ).run {
            init(
                KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build()
            )
            generateKey()
        }
    }

    suspend fun import(resolver: ContentResolver, uri: Uri, remainingBytes: Int): Attachment =
        withContext(Dispatchers.IO) {
            val id = newId()
            val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "Lampiran"
            val mime = resolver.getType(uri)?.takeUnless { it == "application/octet-stream" }
                ?: when (name.substringAfterLast('.').lowercase()) {
                    "txt", "md", "csv", "json" -> "text/plain"
                    "jpg", "jpeg" -> "image/jpeg"
                    "png" -> "image/png"
                    "webp" -> "image/webp"
                    "gif" -> "image/gif"
                    else -> ""
                }
            require(isText(mime) || mime in supportedBinary) { "Format lampiran tidak didukung." }
            val limit = if (isText(mime)) minOf(remainingBytes, 128 * 1024) else remainingBytes
            require(limit > 0) { "Total lampiran melebihi 10 MB." }
            val file = File(attachmentDirectory, id)
            try {
                val size = resolver.openInputStream(uri)?.use { input ->
                    file.outputStream().use { output ->
                        var total = 0
                        val buffer = ByteArray(8192)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            require(total <= limit) { "Lampiran melebihi batas ukuran." }
                            output.write(buffer, 0, count)
                        }
                        total
                    }
                } ?: error("Lampiran tidak bisa dibuka.")
                Attachment(id, name, mime, size)
            } catch (error: Exception) {
                file.delete()
                throw error
            }
        }

    suspend fun saveGeneratedAttachment(name: String, mime: String, bytes: ByteArray): Attachment =
        withContext(Dispatchers.IO) {
            require(mime in supportedBinary) { "Format lampiran tidak didukung." }
            require(bytes.size <= ATTACHMENT_LIMIT) { "Lampiran melebihi batas ukuran." }
            val id = newId()
            val file = File(attachmentDirectory, id)
            try {
                file.writeBytes(bytes)
                Attachment(id = id, name = name, mime = mime, size = bytes.size)
            } catch (error: Exception) {
                file.delete()
                throw error
            }
        }

    fun attachmentExists(attachment: Attachment): Boolean =
        File(attachmentDirectory, attachment.id).isFile

    fun attachmentBytes(attachment: Attachment): ByteArray =
        File(attachmentDirectory, attachment.id).readBytes()

    fun deleteAttachment(attachment: Attachment) {
        File(attachmentDirectory, attachment.id).delete()
    }

    companion object {
        private const val KEY_OVERLAY_LEFT_SIDE = "overlay_left_side"
        private const val KEY_FLOAT_TUTORIAL_COMPLETED = "float_tutorial_completed"
        const val ATTACHMENT_LIMIT = 10 * 1024 * 1024
        val supportedBinary = setOf("image/jpeg", "image/png", "image/webp", "image/gif")
        fun isText(mime: String): Boolean = mime.startsWith("text/") || mime == "application/json"
    }
}

/**
 * Seeds OpenCode Free as the default active provider on first launch when no provider
 * is configured yet, while preserving user deletions via defaultProviderSeeded.
 */
internal fun ensureDefaultOpenCodeProvider(state: ChatState): ChatState {
    if (state.defaultProviderSeeded) return state
    if (state.providers.isNotEmpty()) return state.copy(defaultProviderSeeded = true)
    val models = BuiltinProviders.defaultOpenCodeModels()
    val defaultProvider = ProviderConfig(
        id = "default-opencode",
        label = Protocol.OpenCode.label,
        protocol = Protocol.OpenCode,
        baseUrl = Protocol.OpenCode.defaultUrl,
        models = models
    )
    val firstModel = models.first()
    val conversations = if (state.conversations.isEmpty()) {
        listOf(
            Conversation(
                providerId = defaultProvider.id,
                modelId = firstModel.id,
                effort = firstModel.effectiveEffort(null)
            )
        )
    } else {
        state.conversations
    }
    return state.copy(
        providers = listOf(defaultProvider),
        conversations = conversations,
        selectedId = state.selectedId ?: conversations.firstOrNull()?.id,
        defaultProviderSeeded = true
    )
}

/**
 * Decodes current ChatState JSON and migrates legacy single-model profiles into the
 * multi-model OpenAI Compatible / Anthropic Compatible ProviderConfig schema.
 */
internal fun parseOrMigrateChatState(raw: String): ChatState {
    val root = runCatching { chatJson.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: return ChatState()
    if (root["providers"] is JsonArray) {
        return runCatching { chatJson.decodeFromString<ChatState>(raw) }.getOrDefault(ChatState())
    }
    val legacyProfiles = root.items("profiles")
    if (legacyProfiles.isEmpty()) return ChatState()

    val migratedProviders = legacyProfiles.mapNotNull { item ->
        val id = item.string("id")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
        val protocol = when (item.string("protocol")) {
            "OpenAI", "Compatible", "OpenAiCompatible" -> Protocol.OpenAiCompatible
            "Anthropic", "AnthropicCompatible" -> Protocol.AnthropicCompatible
            else -> return@mapNotNull null
        }
        val baseUrl = item.string("baseUrl")?.takeIf { it.isNotBlank() } ?: protocol.defaultUrl
        val label = item.string("label")?.takeIf { it.isNotBlank() } ?: protocol.label
        val modelId = item.string("model")?.trim().orEmpty()
        val effort = item.string("effort")?.trim()?.takeIf { it.isNotEmpty() }
        val images = item["images"]?.jsonPrimitive?.booleanOrNull == true
        val tools = item["tools"]?.jsonPrimitive?.booleanOrNull == true
        val models = if (modelId.isNotEmpty()) {
            listOf(
                ModelConfig(
                    id = modelId,
                    supportsImages = images,
                    supportsTools = tools,
                    supportsWebSearch = false,
                    efforts = if (effort != null) listOf(effort) else emptyList(),
                    defaultEffort = effort,
                    effortRequestSpec = protocol.defaultEffortSpec
                )
            )
        } else {
            emptyList()
        }
        ProviderConfig(
            id = id,
            label = label,
            protocol = protocol,
            baseUrl = baseUrl,
            models = models
        )
    }

    val validProviderIds = migratedProviders.mapTo(mutableSetOf()) { it.id }
    val migratedConversations = root.items("conversations").mapNotNull { conv ->
        val profileObj = conv.child("profile") ?: return@mapNotNull null
        val providerId = profileObj.string("id")?.takeIf { it in validProviderIds } ?: return@mapNotNull null
        val modelId = profileObj.string("model").orEmpty()
        val effort = profileObj.string("effort")
        val messages = runCatching {
            val array = conv["messages"] ?: return@runCatching emptyList()
            chatJson.decodeFromString<List<Message>>(array.toString())
        }.getOrDefault(emptyList())
        Conversation(
            id = conv.string("id") ?: newId(),
            providerId = providerId,
            modelId = modelId,
            effort = effort,
            title = conv.string("title") ?: "Percakapan baru",
            messages = messages
        )
    }

    val selectedId = root.string("selectedId")?.takeIf { id -> migratedConversations.any { it.id == id } }
        ?: migratedConversations.firstOrNull()?.id

    return ChatState(
        providers = migratedProviders,
        conversations = migratedConversations,
        selectedId = selectedId
    )
}
