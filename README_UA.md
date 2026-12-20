<div align="center">
  <img src="docs/assets/icon.png" width="112" height="112" alt="Flow TV Launcher" style="border-radius: 26px;" />

  # Flow TV Launcher

  **Легкий лаунчер для Android TV 9+ проєкторів і приставок у стилі Apple TV (Liquid Glass) — із живим відео-фоном Google Flow TV, сенсорами Home Assistant у реальному часі та локальним розумним алгоритмом Smart Pulse.**

  [**Завантажити APK**](https://github.com/LipNip/flow-tv-launcher/releases/latest) · [**English README**](README.md)
</div>

---

> **Важливо:** це **не прошивка ОС**, а **оболонка (лаунчер, APK)** поверх рідного Android TV 9+. Усі драйвери проєктора (автофокус, трапеція, HDMI, Wi-Fi, Bluetooth) залишаються рідними, а старе меню завжди можна повернути за кілька секунд.

## Скріншоти (Wanbo T6 Max · 1920×1080)

| Головний екран (Flow TV + Smart Pulse) | Чистий Ambient-режим Flow TV |
| :---: | :---: |
| ![Головний екран](docs/screenshots/home.png) | ![Ambient режим](docs/screenshots/ambient.png) |

| 48 каналів Flow TV | Усі програми (автоколір під бренд) |
| :---: | :---: |
| ![Канали Flow TV](docs/screenshots/channels.png) | ![Усі програми](docs/screenshots/apps.png) |

| Центр керування | Home Assistant Live (2 знаки після коми) |
| :---: | :---: |
| ![Центр керування](docs/screenshots/control-center.png) | ![Клімат Home Assistant](docs/screenshots/climate.png) |

## Можливості
- **Реальний стрім Google Flow TV (нуль вшитих відео):** підтягує всі **48 каналів** напряму по HTTPS із `labs.google/flow/tv/channels` через один екземпляр Media3 ExoPlayer із плавним crossfade-переходом (оптимізовано під 2 ГБ ОЗП).
- **Android 7.0+ (API 24+)** — підтримує Android TV / Google TV приставки й телевізори, смарт-проєктори, Fire OS 6+ та горизонтальні Android-планшети (`720p / 1080p / 4K` + touch). Автоматично приховує `Фокус` на звичайних ТВ/приставках без оптики keystone.
- **Справжній Liquid Glass рушій (адаптований під 2 ГБ ОЗП):** за мотивами `Kyant0/AndroidLiquidGlass` — живий розмитий і насичений (`1.5×`) фон Flow TV з оптичним заломленням `circleMap` через GPU mesh, суцільні squircle-кути, двосторонні бліки Френеля 45°, хроматична облямівка та пружинна скляна капсула у доці. У Центрі керування є перемикач **Liquid / Lite**.
- **Двомовність `UK / EN`:** автоматично береться з системи й перемикається в один клік у Центрі керування.
- **Редагування всіх 4 `entity_id` Home Assistant** прямо у вікні клімату без перезбірки APK.
- **Миттєві мініатюри каналів Flow TV:** обмежений дисковий кеш (`12 МБ`) для прев'ю 48 каналів *(відео, як і раніше, не кешуються й не вшиваються — лише живий HTTPS-стрім)*.
- **Автоколір під бренд кожної програми:** `AppColorExtractor` бере реальний домінуючий колір прямо з логотипа APK + точні градієнти для популярних програм.
- **Smart Pulse (локальний алгоритм без хмари):** 4 нижні картки адаптуються під частоту запусків (згасання за 7 днів), часовий ритм (без виводу годинника), Markov-переходи («що зазвичай відкриваєш після X»), повернення до щойно відкритої програми, стан кімнати з Home Assistant і нові канали Flow TV.
- **Home Assistant у реальному часі (2 знаки після коми):** миттєвий **WebSocket (`state_changed`)** + резервний REST кожні 5 с (температура, вологість, освітленість у `lx`, тиск у `mmHg`) та авто-затемнення для темної кімнати.
- **Підтримка YouTube без реклами:** плитка YouTube автоматично підхоплює встановлений **[TizenTube Cobalt](https://github.com/reisxd/TizenTubeCobalt)** (або SmartTube). *(Не вшивається в реліз.)*
- **Чистий каталог програм:** великі логотипи, мінімалістична зірочка `★` лише на закріплених, довгий `OK` або `Menu` — закріпити в док.
- **Аварійний вихід:** затисни кнопку **Назад (Back)** — завжди відкриються системні налаштування Android.

## Встановлення (Windows PowerShell)

1. На проєкторі/приставці увімкни *Параметри розробника → Налагодження по мережі (ADB)* і подивись IP.
2. Завантаж APK із [**Releases**](https://github.com/LipNip/flow-tv-launcher/releases/latest).
3. Запусти:
```powershell
# Безпечний тест (старе меню не чіпаємо)
.\scripts\install_to_projector.ps1 -ProjectorIp 192.168.1.50 -ApkPath .\FlowTvLauncher-v1.1.0.apk -Mode TestOnly

# Повна заміна HOME (вимикає, НЕ видаляє старий лаунчер + вмикає перехоплення кнопки Home)
.\scripts\install_to_projector.ps1 -ProjectorIp 192.168.1.50 -ApkPath .\FlowTvLauncher-v1.1.0.apk -Mode FullReplace
```
*(Скрипт сам пробує порти `5555` і `3333`, як на Wanbo T6 Max.)*

### Повний відкат
```powershell
.\scripts\rollback_launcher.ps1 -ProjectorIp 192.168.1.50
```

## Налаштування Home Assistant
1. У Home Assistant: **Профіль → Безпека → Довгострокові токени доступу → Створити токен**.
2. Натисни на ліву верхню капсулу сенсорів (або *Центр керування → Home Assistant*).
3. Введи адресу (`http://homeassistant.local:8123` або свою локальну IP) і токен.
4. Редагуй усі 4 `entity_id` прямо у вікні клімату на ТВ (за замовчуванням: `sensor.temperature`, `sensor.humidity`, `sensor.illuminance`, `sensor.pressure`).

## Перевірено на
- **Wanbo T6 Max** (`Android 9`, `armeabi-v7a`, 2 ГБ ОЗП, `1920×1080 @ 300 dpi`) — `~130–165 МБ` ОЗП у роботі.
- Ліцензія: **MIT** ([LICENSE](LICENSE)).
