package gains.platform

import gains.core.KeyValueStore

/** File transfers only complete after the user chooses a document or confirms a destination. */
interface AppPlatform : KeyValueStore {
    fun importJson(onResult: (Result<String?>) -> Unit)
    fun exportJson(name: String, text: String, onResult: (Result<Boolean>) -> Unit)
    fun exportRawHistory(name: String, onResult: (Result<Boolean>) -> Unit)
    fun copyText(text: String)
    fun pasteText(): String?
}
