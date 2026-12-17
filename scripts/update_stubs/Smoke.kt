package org.partituras.app.updates

import java.net.URI

fun main() {
    val source = URI("https://pentario.example/version.json")
    check(UpdateFeedRules.resolveApk(source, "./downloads/PENTARIO-1.0.apk") ==
        "https://pentario.example/downloads/PENTARIO-1.0.apk")
    check(UpdateFeedRules.resolveApk(source, "https://pentario.example/PENTARIO-1.1.apk") ==
        "https://pentario.example/PENTARIO-1.1.apk")
    val wrong = listOf("http://pentario.example/release.apk", "https://other.invalid/app.apk",
        "//other.invalid/app.apk", "../release.zip", "app.apk?token=secret", "app.apk#part",
        "https://user:pass@pentario.example/app.apk", "")
    for (url in wrong) {
        check(runCatching { UpdateFeedRules.resolveApk(source, url) }.isFailure) { url }
    }
    check(UpdateFeedRules.validVersion(82, "0.77.1"))
    check(!UpdateFeedRules.validVersion(0, "0.77.1"))
    check(!UpdateFeedRules.validVersion(82, "0.78.0;rm"))
    check(!UpdateFeedRules.validVersion(Int.MAX_VALUE.toLong()+1, "1.0.0"))
    println("Update feed rules: 14/14 checks passed (offline)")
}
