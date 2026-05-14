package com.listenai.localparlor.core.model

object ModelOutputParser {
  fun extractTaggedValue(text: String, tag: String): String {
    val regex = Regex("""<$tag>\s*(.*?)\s*</$tag>""", RegexOption.DOT_MATCHES_ALL)
    return regex.find(text)?.groupValues?.get(1)?.trim().orEmpty()
  }

  fun cleanReply(text: String): String {
    val withoutReasoning =
      text
      .replace(Regex("""<think>.*?</think>""", RegexOption.DOT_MATCHES_ALL), "")
      .trim()
    if (Regex("""<reply\s*""").matches(withoutReasoning)) return ""
    return withoutReasoning
      .replace(Regex("""^\s*<reply>\s*"""), "")
      .replace(Regex("""\s*</reply>\s*$"""), "")
      .replace(Regex("""\s*</?reply\s*$"""), "")
      .trim()
  }
}
