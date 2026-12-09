package com.learn.deutsch.utils

/** Every fixed server address, path and query name the app uses. User-set URLs live in Settings. */
object CommonUrl {
    // Translation: MyMemory (Retrofit base URL)
    const val MY_MEMORY_BASE = "https://api.mymemory.translated.net/"
    const val MY_MEMORY_GET = "get"
    const val QUERY_TEXT = "q"
    const val QUERY_LANG_PAIR = "langpair"

    /** Path appended to the user's translation proxy URL. */
    const val PROXY_TRANSLATE = "translate"

    // AI tutor (OpenAI-compatible)
    const val POLLINATIONS_AI_BASE = "https://text.pollinations.ai/openai"
    const val GROQ_AI_BASE = "https://api.groq.com/openai/v1"
    const val OPENROUTER_AI_BASE = "https://openrouter.ai/api/v1"
    const val CHAT_COMPLETIONS = "chat/completions"

    /** Wikipedia page summary (lead photo for AI Speech); the article title is appended. */
    const val WIKI_SUMMARY = "https://en.wikipedia.org/api/rest_v1/page/summary/"

    /** All media of a Wikipedia article (AI Speech photo gallery); the article title is appended. */
    const val WIKI_MEDIA_LIST = "https://en.wikipedia.org/api/rest_v1/page/media-list/"

    /**
     * Open verse image search (free, no key; 100/min, 1,000/day per device): openly licensed photos
     * from Flickr, Wikimedia Commons, museums and more. Query parameters are appended.
     */
    const val OPEN_VERSE_IMAGES = "https://api.openverse.org/v1/images/"

    /** Open verse music search (same service and limits): AI Speech background music. */
    const val OPEN_VERSE_AUDIO = "https://api.openverse.org/v1/audio/"

    /** YouTube Data API v3 (Videos tab): `search` and `videos` are appended. Needs youtube.apiKey. */
    const val YOUTUBE_API = "https://www.googleapis.com/youtube/v3/"

    /** Official YouTube IFrame player API, loaded into the Videos tab's WebView. */
    const val YOUTUBE_IFRAME_API = "https://www.youtube.com/iframe_api"

    /** On-device model for offline Talk with AI. */
    const val OFFLINE_MODEL =
        "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm"
}
