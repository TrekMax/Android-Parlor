package com.listenai.localparlor.core.model

object ModelOutputParser {
  fun extractTaggedValue(text: String, tag: String): String {
    val regex = Regex("""<$tag>\s*(.*?)\s*</$tag>""", RegexOption.DOT_MATCHES_ALL)
    return regex.find(text)?.groupValues?.get(1)?.trim().orEmpty()
  }

  fun cleanReply(text: String): String {
    return text
      .replace(Regex("""<think>.*?</think>""", RegexOption.DOT_MATCHES_ALL), "")
      .replace(Regex("""</?reply>"""), "")
      .trim()
  }
}
