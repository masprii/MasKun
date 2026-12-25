package com.maskun.app

enum class AiExecutionRoute {
    API,
    BROWSER_ASSISTED,
    UNAVAILABLE
}

/**
 * Central routing policy.
 * API providers execute prompts automatically. Muse/Claude browser sessions are
 * interactive only: MasKun opens the isolated session and prepares a prompt,
 * but does not inject text into or scrape the provider's website.
 */
object AiExecutionRouter {
    fun route(account: AiAccount): AiExecutionRoute {
        if (!account.enabled) return AiExecutionRoute.UNAVAILABLE
        if (AiApiClient.supportsApi(account) && account.apiKey.isNotBlank()) {
            return AiExecutionRoute.API
        }
        if (account.provider.equals("Muse", true) || account.provider.equals("Claude", true)) {
            return AiExecutionRoute.BROWSER_ASSISTED
        }
        return AiExecutionRoute.UNAVAILABLE
    }

    fun routeLabel(account: AiAccount): String = when (route(account)) {
        AiExecutionRoute.API -> "API otomatis"
        AiExecutionRoute.BROWSER_ASSISTED -> "Browser-assisted"
        AiExecutionRoute.UNAVAILABLE -> "Tidak tersedia"
    }

    fun buildTaskPrompt(group: WorkGroup, task: GroupTask, skill: WorkSkill?): String =
        "Anda adalah anggota tim AI dalam proyek MasKun. " +
            "Tujuan proyek: ${group.goal}. " +
            "Tugas: ${task.title}. Instruksi: ${task.description}. " +
            (skill?.let { "Skill: ${it.name}. Instruksi skill: ${it.instructions}. " } ?: "") +
            "Berikan hasil yang jelas, terstruktur, dan langsung menjawab tugas. " +
            "Jika ada keterbatasan data, nyatakan secara jujur."
}
