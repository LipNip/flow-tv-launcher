package com.flowtv.launcher.data

import java.util.Locale

/**
 * Lightweight instant UK / EN string layer so the user can flip language
 * live inside Control Center without restarting the launcher.
 */
object Strings {
    enum class Lang(val code: String) { UK("uk"), EN("en") }

    @Volatile
    var current: Lang = detectSystemLang()

    fun detectSystemLang(): Lang {
        val code = Locale.getDefault().language.lowercase()
        return if (code == "uk" || code == "ua") Lang.UK else Lang.EN
    }

    fun setByCode(code: String?) {
        current = when (code?.lowercase()) {
            "uk" -> Lang.UK
            "en" -> Lang.EN
            else -> detectSystemLang()
        }
    }

    private fun t(uk: String, en: String): String = if (current == Lang.UK) uk else en

    val appsPortal get() = t("Програми", "Apps")
    val allAppsTitle get() = t("Усі програми", "All Apps")
    val open get() = t("Відкрити", "Open")
    val openCatalog get() = t("Відкрити каталог", "Browse Apps")
    val back get() = t("Назад", "Back")
    val pause get() = t("Пауза", "Pause")
    val play get() = t("Пуск", "Play")
    val next get() = t("Далі →", "Next →")
    val channels get() = t("Канали", "Channels")
    val flowChannelsTitle get() = t("Канали Flow TV", "Flow TV Channels")
    val controlCenter get() = t("Центр керування", "Control Center")
    val flowBgLabel get() = t("Flow TV фон", "Flow TV backdrop")
    val searchHint get() = t("Пошук програм...", "Search apps...")
    val focusLabel get() = t("Фокус", "Focus")
    val focusFull get() = t("Фокус / Трапеція", "Focus / Keystone")
    val hdmiLabel get() = t("HDMI", "HDMI")
    val hdmiFull get() = t("HDMI вхід", "HDMI Input")
    val systemLabel get() = t("Система", "System")
    val androidSettings get() = t("Налаштування Android", "Android Settings")
    val haClimateTitle get() = t("Клімат і світло в кімнаті", "Room Climate & Light")
    val haClimateBtn get() = t("Home Assistant · Клімат", "Home Assistant · Climate")
    val saveAndRefresh get() = t("Зберегти і оновити", "Save & Refresh")
    val temp get() = t("Температура", "Temperature")
    val humidity get() = t("Вологість", "Humidity")
    val light get() = t("Світло", "Light")
    val pressure get() = t("Тиск", "Pressure")
    val mmHg get() = t("мм", "mmHg")
    val autoDim get() = t("Авто-темрява", "Auto-dim")
    val on get() = t("УВІМК", "ON")
    val off get() = t("ВИМК", "OFF")
    val nightBrightness get() = t("Нічна яскравість", "Night brightness")
    val textContrast get() = t("Контраст під текстом", "Text contrast")
    val glassMode get() = t("Скло: ", "Glass: ")
    val glassLiquid get() = t("Прозоре", "Clear")
    val glassLite get() = t("Щільне", "Classic")
    val languageBtn get() = t("Мова: UK", "Language: EN")
    val haSaved get() = t("Home Assistant оновлено", "Home Assistant updated")
    val pinned get() = t("закріплено у док", "pinned to dock")
    val unpinned get() = t("прибрано з доку", "removed from dock")
    val dockFull get() = t("Максимум 6 програм у доці", "Max 6 apps in dock")
    val playingNow get() = t("● Зараз грає", "● Playing now")
    val flowPaused get() = t("Flow TV на паузі", "Flow TV paused")
    val flowNoNet get() = t("Немає мережі · Flow TV", "Offline · Flow TV")
    val flowErr get() = t("Помилка стріму Flow TV", "Flow TV stream error")
    val noToken get() = t("Потрібен токен · ", "Token needed · ")
    val offline get() = t("Офлайн · ", "Offline · ")
    val cached get() = t("Знімок · ", "Cached · ")
    val connecting get() = t("Підключення · ", "Connecting · ")
    val addHaTokenHint get() = t("Додай Long-Lived токен у меню Клімат", "Add Long-Lived token in Climate")
    val haUnreachable get() = t("Сервер HA недоступний", "HA server unreachable")
    val haLocal get() = t("локально", "local")
    val sensorIdsHint get() = t("Сенсори (entity_id)", "Sensor entity IDs")
    val notInstalled get() = t("Не встановлено", "Not installed")
    val appBadge get() = t("Додаток", "App")
    val ytBadgeCobalt get() = t("TizenTube · Без реклами", "TizenTube · Ad-free")
    val ytBadgeSmart get() = t("Без реклами", "Ad-free")
    val ytBadgeOfficial get() = t("Офіційний клієнт", "Official client")
    val ytSubCobalt get() = t(
        "TizenTube Cobalt · Офіційний дизайн YouTube TV без реклами та зі SponsorBlock.",
        "TizenTube Cobalt · Official YouTube TV interface with ad-blocking and SponsorBlock."
    )
    val ytSubSmart get() = t(
        "SmartTube · Швидкий клієнт YouTube без реклами та зі SponsorBlock.",
        "SmartTube · Lightweight ad-free YouTube TV client with SponsorBlock."
    )
    val twitchBadge get() = t("Прямі ефіри", "Live streams")
    val twitchSub get() = t("Прямі трансляції у високій якості з плавним керуванням пультом.", "Live channels in high quality with smooth remote navigation.")
    val netflixBadge get() = t("Серіали й кіно", "Movies & TV")
    val mediaCenterBadge get() = t("Медіацентр", "Media center")
    val installedSub get() = t("Встановлений додаток.", "Installed app.")
    val lowLatency get() = t("Low Latency", "Low Latency")
    val hdmiSub get() = t("Миттєвий перехід на консоль, ПК або приставку.", "Switch straight to console, PC, or external box.")
    val focusSub get() = t("Автофокус і корекція трапеції проєктора.", "Auto-focus and keystone correction.")
    val settingsSub get() = t("Системні налаштування Wi-Fi, Bluetooth, звуку та оновлень.", "System Wi-Fi, Bluetooth, sound, and update settings.")
    val portalSub get() = t("Усі встановлені додатки пристрою.", "All installed apps on this device.")

    // Smart Pulse labels
    val tagNow get() = t("Щойно", "Recent")
    val tagNext get() = t("Далі?", "Next?")
    val tagRhythm get() = t("Твій ритм", "Your rhythm")
    val tagDark get() = t("Для темряви", "Dark room")
    val tagCinema get() = t("Кіно", "Cinema")
    val tagLight get() = t("Світло", "Bright")
    val tagDry get() = t("Сухо", "Dry")
    val tagHumid get() = t("Волого", "Humid")
    val tagWarm get() = t("Тепло", "Warm")
    val tagCool get() = t("Свіжо", "Cool")
    val tagPressDown get() = t("Тиск ↓", "Press ↓")
    val tagOptics get() = t("Оптика", "Optics")
    val tagSignal get() = t("Сигнал", "Input")
    val subContinue get() = t("Продовжити перегляд", "Continue watching")
    val subJustNow get() = t("Незавершена сесія · щойно", "Active session · just now")
    fun subMinsAgo(m: Long) = t("Повернутися · $m хв тому", "Resume · $m min ago")
    fun subAfter(name: String) = t("Ти часто відкриваєш після $name", "Often opened after $name")
    val subFreq get() = t("Один із твоїх частих виборів зараз", "A frequent pick around now")
    val subDarkPick get() = t("Ідеально під низьке світло", "Great for low room light")
    val subConnectHa get() = t("Додай токен Home Assistant", "Add Home Assistant token")
    val titleConnectHa get() = t("Підключи дім", "Connect Home")
    val subCalmFlow get() = t("Спокійний фон під темну кімнату", "Calm backdrop for dark room")
    val subFreshFlow get() = t("Свіжий арт-канал · Veo 2", "Fresh art channel · Veo 2")
    val subFlow48 get() = t("48 каналів · прямий ефір", "48 channels · live stream")
    val subFocusStart get() = t("Швидке підрівнювання на старті", "Quick alignment on start")
    val subFocusCal get() = t("Калібрування картинки", "Picture calibration")
    val subHdmi get() = t("Консоль або ноутбук · Low Lag", "Console or laptop · Low Lag")
    val subHumidify get() = t("Варто зволожити повітря", "Consider humidifying")
    val subVentilate get() = t("Можна провітрити кімнату", "Good time to ventilate")
    val subCinemaComfort get() = t("Авто-комфорт для проєктора", "Auto-comfort active")
    val subHighContrast get() = t("Підвищений контраст екрана", "Boosted UI contrast")
    val titleAllFlow get() = t("Усі канали Flow TV", "All Flow TV Channels")
}
