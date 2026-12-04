<p align="center">
  <a href="https://cleanyour.tv"><img src="https://raw.githubusercontent.com/Gathin23/cleanyourtv/main/docs/banner.png" alt="CleanYourTV. Ваш телевизор, только без рекламы. Уберите лишнее с любого Android TV или Google TV по Wi-Fi и замените главный экран, забитый рекламой, на чистый лаунчер в стиле Apple TV. Без root, без кабеля, ничего не удаляется, а откат — одна строка." width="800"></a>
</p>

<p align="center">
  Читать на: <a href="README.md">English</a> · <a href="README.he.md" lang="he" dir="rtl">עברית</a> · <a href="README.zh-CN.md">简体中文</a> · <a href="README.zh-TW.md">正體中文</a> · <a href="README.vi.md">Tiếng Việt</a> · <a href="README.ja.md">日本語</a> · <a href="README.it.md">Italiano</a> · <a href="README.pt-BR.md">Português</a> · <a href="README.nl.md">Nederlands</a> · <a href="README.de.md">Deutsch</a> · Русский · <a href="README.uk.md">Українська</a> · <a href="README.tr.md">Türkçe</a> · <a href="README.uz.md">Oʻzbekcha</a> · <a href="README.fr.md">Français</a> · <a href="README.es.md">Español</a> · <a href="README.el.md">Ελληνικά</a>
</p>

<p align="center">
  <a href="https://github.com/Gathin23/cleanyourtv/stargazers"><img src="https://img.shields.io/github/stars/Gathin23/cleanyourtv?style=flat&cacheSeconds=1800&color=cfffcf&labelColor=15181e" alt="Звёзды"></a>
  <a href="https://github.com/Gathin23/cleanyourtv/pulls?q=is%3Amerged"><img src="https://img.shields.io/github/issues-search?query=repo%3AGathin23%2Fcleanyourtv%20is%3Apr%20is%3Amerged&style=flat&cacheSeconds=1800&label=merged%20PRs&color=cfffcf&labelColor=15181e" alt="Принятые PR"></a>
  <a href="https://github.com/Gathin23/cleanyourtv/network/members"><img src="https://img.shields.io/github/forks/Gathin23/cleanyourtv?style=flat&cacheSeconds=1800&color=cfffcf&labelColor=15181e" alt="Форки"></a>
  <a href="https://github.com/Gathin23/cleanyourtv/graphs/contributors"><img src="https://img.shields.io/github/contributors/Gathin23/cleanyourtv?style=flat&cacheSeconds=1800&color=cfffcf&labelColor=15181e" alt="Участники"></a>
  <a href="https://buymeacoffee.com/gathint"><img src="https://img.shields.io/badge/support-%E2%9D%A4-ff5e8a?style=flat&labelColor=15181e" alt="Поддержать проект, угостить кофе"></a>
  <a href="https://www.producthunt.com/products/cleanyourtv"><img src="https://img.shields.io/badge/Product%20Hunt-upvote%20%E2%96%B2-da552f?style=flat&logo=producthunt&logoColor=white&labelColor=15181e" alt="CleanYourTV на Product Hunt"></a>
</p>

<p align="center">
  <a href="docs/PRESS.md"><img src="docs/card.jpg" alt="529 моделей телевизоров · 145 брендов · 32 языка · лаунчер на 602 КБ. О проекте писали TechCrunch, TechRadar, Tom's Guide, Mashable, Android Authority, XDA, FlatpanelsHD, It's FOSS, Phandroid, GIGAZINE, Xataka, WinFuture, Frandroid, Macitynet, Techaeris, TechPP и ещё 579 изданий: 595 статей из 58 стран. До: стандартный главный экран Google TV со спонсорской рекламой. После: лаунчер Clean Your TV. Репозиторий №1 в трендах недели 19–25 октября 2026 года по данным trendshift.io." width="800"></a>
</p>

## Этот форк

Этот форк добавляет несколько вещей вокруг одной конкретной установки NVIDIA SHIELD TV. Всё остальное ниже — исходный проект.

<p align="center"><img src="themes/xiaomiao/screenshot.jpg" width="640" alt="Тема xiaomiao: один ряд дока из матового стекла поверх плавно текущего фона в цветах приложения в фокусе"></p>

- **[Тема xiaomiao](themes/README.md#xiaomiao)**: все приложения в одном ряду дока из матового стекла, медленно
  текущий фон в цветах приложения в фокусе, стеклянные кнопки, выпадающие списки и панели настроек, капсула
  громкости и мягкий переход к заставке. Собрана только из переключателей этого лаунчера, которые по умолчанию
  выключены, поэтому работает на любом Android TV: установите лаунчер из этого репозитория командой
  `INPUT_KEY_SERVICE=1 RESTORE_KEY_SERVICES=1 TV_HOST=<tv ip> launcher/build-and-install.sh`, затем
  `TV_HOST=<tv ip> tools/theme.sh themes/xiaomiao`.
- **[Пульт на телефоне](remote/README.ru.md)**: Android-приложение для Shield с сенсорной панелью для свайпов, вводом текста,
  приложениями Shield, полосой «Сейчас играет» с перемоткой, медиакарточкой на экране блокировки, плитками
  быстрых настроек и виджетами для рабочего стола. Никакого облака: после сопряжения по коду, который
  показывается на телевизоре, телефон и Shield общаются через домашний Wi-Fi.
- **[Компаньоны для Shield](shield/README.ru.md)**: помощник, который прячет собственный ползунок громкости Shield и служит
  ответной частью пульта на стороне Shield, заставка Aura Clock с погодой, сетевое меню, дополнение
  [Bluetooth Connect](addons/bluetooth-connect/), расширенное на все сопряжённые устройства с поиском,
  сопряжением и удалением, список очистки, а также `shield/build-and-install.sh` и `shield/restore.sh`, чтобы
  всё это установить или откатить.

## С чего начать

| У вас | Куда идти |
|---|---|
| **Android TV или Google TV** | [Быстрый старт](#быстрый-старт): ассистент для программирования сделает всё примерно за пятнадцать минут. |
| **Телевизор Samsung, LG, Roku, Vizio или Hisense VIDAA** | [cleanyour.tv/not-android](https://cleanyour.tv/not-android): CleanYourTV там не работает, но слежку можно отключить пультом. |
| **Телефон или ноутбук, без агента для программирования** | Одно из [приложений сообщества](https://cleanyour.tv/app) для телефонов на Android, Mac и Windows от независимых разработчиков. |
| **Хотите сначала посмотреть** | [Что вы получите](#что-вы-получите): снимки нового главного экрана. |

**Официальные ссылки:** [cleanyour.tv](https://cleanyour.tv) и этот репозиторий. Другие домены с тем же названием,
например cleanyourtv.com, к проекту не относятся ([#1004](https://github.com/Gathin23/cleanyourtv/issues/1004)).
CleanYourTV не публикует приложений ни в одном магазине приложений, и clean-your-tv.net тоже не наш.

[Как это работает](#как-это-работает) · [Быстрый старт](#быстрый-старт) · [Что вы получите](#что-вы-получите) ·
[Поддерживаемые телевизоры](#поддерживаемые-телевизоры) · [Вручную](#вручную) · [Лаунчер](#лаунчер) ·
[Восстановление](#восстановление-телевизора) · [Обновления прошивки](#после-обновления-прошивки) ·
[Вопросы](#частые-вопросы) · [Участие](#участие-в-проекте)

## Как это работает

У телевизоров на Android такой же отладочный мост, как у Android-телефонов. Включите отладку по USB в
параметрах разработчика на телевизоре, один раз разрешите доступ своему компьютеру — дальше работают
стандартные инструменты Android:

| Шаг | Что происходит |
|---|---|
| **Резервная&nbsp;копия** | Список установленных пакетов и настройки. |
| **Отключение** | Телеметрия производителя, рекламные сервисы, рекомендательные ряды и предустановленный мусор — через `pm disable-user`. Ничего не удаляется, поэтому скрипт восстановления может отменить каждый шаг. |
| **Установка** | Небольшой нативный лаунчер, который становится главным экраном по умолчанию. |

**Без root, без кабеля, ничего не удаляется, а если передумаете — откат одной строкой.**

Лишнее ПО у каждого бренда своё, поэтому промпт заставляет ассистента найти его на вашем телевизоре и
спросить вас, прежде чем трогать то, чем вы, возможно, пользуетесь.

## Быстрый старт

| У вас | Что делать |
|---|---|
| **Компьютер** | Используйте промпт вместе с ассистентом для программирования: три шага ниже. |
| **Компьютер, но без ассистента** | Выполните три шага сами: команды есть в разделе [Вручную](#вручную). |
| **Телефон или ноутбук, без ассистента** | Выберите одно из [приложений сообщества](https://cleanyour.tv/app): бесплатные приложения с открытым кодом от независимых разработчиков, построенные на этих списках телевизоров. |

Три шага ниже рассчитаны на ассистента для программирования: компьютер должен быть в той же сети Wi-Fi, что
и телевизор, с командной оболочкой, Python 3, JDK версии от 17 до 22 и Android SDK platform 34
с build-tools 34 (на нём ассистент собирает лаунчер).
Без ассистента раздел [Вручную](#вручную) — это та же работа, только выполняете её вы, и там же есть
команды установки.

Подойдёт любой из них: Claude Code (на [0G Private Computer](https://pc.0g.ai/?utm_source=cleanyourtv&utm_medium=github&utm_campaign=readme) или с [подпиской Anthropic](https://claude.com/pricing)), [Codex](https://github.com/openai/codex), [Gemini CLI](https://github.com/google-gemini/gemini-cli), [Antigravity CLI](https://antigravity.google/product/antigravity-cli) или [DeepSeek Harness](https://github.com/deepseek-ai/deepseek-harness).

| Где | Что сделать |
|---|---|
| **1. На телевизоре** | Настройки → Настройки устройства → Об устройстве → семь раз нажмите OK на пункте **Сборка** (Build) → назад → Для разработчиков → включите **Отладку по USB**. Если есть переключатель отладки по сети или ADB, включите и его. Не выключайте телевизор. |
| **2. На компьютере** | Клонируйте репозиторий и откройте эту папку в ассистенте (`git clone https://github.com/Gathin23/cleanyourtv`), затем вставьте [`PROMPT.md`](PROMPT.md) и укажите модель своего телевизора. |
| **3. Следите за процессом** | Подтвердите на телевизоре «Разрешить отладку по USB?», затем ответьте на вопросы чек-листа: какими приложениями вы пользуетесь, размер дока и порядок приложений, оставить ли голосового ассистента, Chromecast и обновления. |

Клонировать репозиторий важно: ассистент использует `tools/disable.sh` и `launcher/build-and-install.sh` из этого
репозитория, а не пишет свои, и именно в них живут резервная копия, защита Home и запись для отката.

Ассистент делает резервную копию, убирает лишнее, собирает и устанавливает лаунчер и проверяет каждый шаг
по снимкам экрана, снятым с телевизора. С этим репозиторием в качестве контекста на всё уходит около
пятнадцати минут.

## Что вы получите

Главный экран в стиле Apple TV, который не мешает:

| Элемент | Как это выглядит |
|---|---|
| **Чёрный главный экран** | Док с четырьмя любимыми приложениями в скруглённой полосе — там же, где он у Apple TV. |
| **Верхняя полка** | Крупно показывает название приложения в фокусе на фоне мягкого свечения в цвете, взятом из его обложки. |
| **Остальные приложения сеткой** | Выезжает снизу, когда нажимаете «Вниз». |
| **Одна парящая стеклянная подсветка** | Перепрыгивает с плитки на плитку. Плитка в фокусе приподнимается и показывает своё название. |
| **Три матовые кнопки** | Входы (порты HDMI под именами, которые вы дали им в настройках телевизора, AV, эфирное ТВ), Wi-Fi или Ethernet с названием сети, Настройки. |
| **Приветствие, тонкие часы и дата** | Шрифтом [Outfit](https://fonts.google.com/specimen/Outfit), плюс заставка с часами в том же стиле. Задайте `show_stats` в конфигурации или теме, и под часами появится строка: CPU, свободная память и свободное место. Пока вы её не включите, её нет, и обновляется она только тогда, когда на экране главный экран. |
| **Темы и карточки-модули** | Темы меняют цвета, обои, док и число столбцов без пересборки, а карточки-модули позволяют другим приложениям добавить свою плитку — только с вашего согласия. |

И телевизор, который перестаёт работать против вас: никаких спонсорских рядов, навязчивых подсказок «Discover»,
аналитики, звонящей домой, и приложений, о которых вы не просили.

| | |
|---|---|
| ![Верхняя полка показывает название приложения в фокусе на фоне свечения в его цвете](docs/focus-2-up-netflix.png) | ![Всплывающее окно «Входы»: порты HDMI с тем, что к ним подключено, AV и эфирное ТВ](docs/inputs-menu.jpg) |
| *Верхняя полка и фоновое свечение* | *Входы: HDMI с состоянием подключения, AV, эфирное ТВ* |
| ![Сетка со стеклянной подсветкой на плитке и её названием под ней](docs/focus-1-fancode.png) | ![Заставка с часами: тонкие часы плывут над свечением](docs/clock-screensaver.png) |
| *Сетка, одна стеклянная подсветка, название плитки* | *Заставка с часами плывёт, чтобы ничего не выгорало* |
| ![Тема aurora: обои и тонированные кнопки, переданные без пересборки](themes/aurora/screenshot.jpg) | ![Шесть столбцов и док на шесть приложений из config.json темы](themes/six-columns/screenshot.jpg) |
| *Тема Aurora, переданная через `tools/theme.sh`* | *Шесть столбцов и док на шесть приложений, тот же лаунчер* |
| ![Перемещение плитки: OK удержан, выбрано «Переместить», плитка поднята, остальные затемнены](docs/tile-move.jpg) | ![Библиотека приложений: установленные приложения, одно нажатие возвращает приложение на главный экран](docs/app-library.jpg) |
| *Удерживайте OK на плитке, «Переместить»: стрелки переносят её, «Назад» ставит на место* | *Библиотека приложений: одно нажатие возвращает убранное приложение на главный экран* |

## Поддерживаемые телевизоры

Всё, что работает на **Android TV** или **Google TV**.

| Платформа | Что работает |
|---|---|
| **Android TV, Google TV** | И очистка, и лаунчер. |
| **Fire TV** | Только очистка: Fire OS не отдаёт главный экран сторонним лаунчерам. А на Fire TV Box 2015 года (Fire OS 5) не работает даже она: любой путь через `pm` отклоняется. |
| **Некоторые телевизоры TCL для китайского рынка** | Отказываются устанавливать какой-либо лаунчер вообще; в заголовках их списков это указано. |
| **Samsung (Tizen), LG (webOS), Roku, Vizio, Hisense VIDAA** | Не поддерживаются (нет ADB). Вместо этого отключите слежку: [cleanyour.tv/not-android](https://cleanyour.tv/not-android). В [SHOWCASE.md](SHOWCASE.md#other-platforms-fire-tv-and-lg-webos) есть четыре порта для webOS, а в [docs/devices/samsung-tizen.md](docs/devices/samsung-tizen.md) — что телевизор Samsung 2021 года отвечает по Wi-Fi (ADB нет, а значит, нет и `pm disable-user`), если вы присматриваетесь к порту на Tizen. Для телевизора LG на webOS 26 в [docs/devices/lg-webos.md](docs/devices/lg-webos.md) описаны настройки и фильтрация DNS с правилом брандмауэра против других резолверов. |

Проверенные списки от участников, по одной папке на модель, лежат в [`examples/`](examples/). Бренды с
наибольшим числом списков, каждый со ссылкой на свои модели на сайте:

<!-- tv-brands:start: generated by tools/gen_tables.py from examples/*/tv.json; edit those, not this -->

| | | | | | |
|---|---|---|---|---|---|
| [TCL](https://cleanyour.tv/tvs?q=TCL) · 94 | [Sony](https://cleanyour.tv/tvs?q=Sony) · 53 | [Xiaomi](https://cleanyour.tv/tvs?q=Xiaomi) · 46 | [Philips](https://cleanyour.tv/tvs?q=Philips) · 26 | [Hisense](https://cleanyour.tv/tvs?q=Hisense) · 21 | [Skyworth](https://cleanyour.tv/tvs?q=Skyworth) · 20 |
| [SHARP](https://cleanyour.tv/tvs?q=SHARP) · 12 | [Amazon Fire TV](https://cleanyour.tv/tvs?q=Amazon%20Fire%20TV) · 9 | [Haier](https://cleanyour.tv/tvs?q=Haier) · 8 | [Panasonic](https://cleanyour.tv/tvs?q=Panasonic) · 8 | [BenQ](https://cleanyour.tv/tvs?q=BenQ) · 7 | [JVC](https://cleanyour.tv/tvs?q=JVC) · 7 |
| [Thomson](https://cleanyour.tv/tvs?q=Thomson) · 6 | [Toshiba](https://cleanyour.tv/tvs?q=Toshiba) · 6 | [Acer](https://cleanyour.tv/tvs?q=Acer) · 4 | [CHiQ](https://cleanyour.tv/tvs?q=CHiQ) · 4 | [Formovie](https://cleanyour.tv/tvs?q=Formovie) · 4 | [Nokia](https://cleanyour.tv/tvs?q=Nokia) · 4 |
| [NVIDIA Shield](https://cleanyour.tv/tvs?q=NVIDIA%20Shield) · 4 | [OnePlus](https://cleanyour.tv/tvs?q=OnePlus) · 4 | [Artel](https://cleanyour.tv/tvs?q=Artel) · 3 | [FFalcon](https://cleanyour.tv/tvs?q=FFalcon) · 3 | [Google](https://cleanyour.tv/tvs?q=Google) · 3 | [Grundig](https://cleanyour.tv/tvs?q=Grundig) · 3 |
| [Master-G](https://cleanyour.tv/tvs?q=Master-G) · 3 | [Motorola](https://cleanyour.tv/tvs?q=Motorola) · 3 | [Noblex](https://cleanyour.tv/tvs?q=Noblex) · 3 | [onn](https://cleanyour.tv/tvs?q=onn) · 3 | [RCA](https://cleanyour.tv/tvs?q=RCA) · 3 | [Redmi](https://cleanyour.tv/tvs?q=Redmi) · 3 |

<details>
<summary>+98 more brands and 17 projector brands</summary>

**RockTek** 3 · **Vidda** 3 · **Vu** 3 · **BTV** 2 · **Challenger** 2 · **DEXP** 2 · **EKO** 2 · **Hitachi** 2 ·
**Insignia Fire TV** 2 · **Kalley** 2 · **Kogan** 2 · **Lumio** 2 · **Next** 2 · **PRISM+** 2 · **Sankey** 2 ·
**Sber** 2 · **Síragon** 2 · **TIM** 2 · **Verizon** 2 ·
AiPro2K · AiPro4K · AIWA · AQUA · ASUS · Beko · Bell Canada · BGH · BPL · Caxium · Cecotec · Compac ·
Continental Edison · Daewoo · Dcolor · Dialog · Durabrand · DYON · Element · ENGY · Essentiel b · Formuler · Freebox ·
Glofiish · HAAM · Hikeen · Homatics · Home+ · Impex · INCLO · Indurama · Jio · Karbonn · KIVI · Kodak · Koryo · KTC ·
KUNFT · Liberton · LYNCAST · Magyar Telekom · MarQ · MECOOL · MediaTek · Metz · MTC · OK. · OPPO · Panavox · PEAQ ·
Philco · Polytron · PPTV · Prosonic · realme · Rockchip · Salora · SAMPO · SANYO · Seleco · Smarttech · STRONG ·
SunWind · Super General · Supersonic · TD Systems · Tele System · Tesla · TiVo · Tornado · Turbo-X · Turkcell · Tuvio ·
VISIO · Vision · Vityas · Vivensis · VSTV · X.Vision ·
Alwtniet, Anker Nebula, Aurzen, BYINTEK, Chihi, Dangbei, Epson, Gadnic, HOTACK, HY320, JMGO, Magcubic, Nonete, Portronics, Stellamore, Wanbo and XGIMI projectors

</details>

<!-- tv-brands:end -->

**Найдите свой телевизор:** поиск на [cleanyour.tv/tvs](https://cleanyour.tv/tvs) или полная таблица в
[examples/README.md](examples/README.md).

Вашего телевизора здесь нет? Промпт сам найдёт лишнее ПО. Добавьте потом свой список, и следующий
владелец такой же модели пропустит этот шаг: [CONTRIBUTING.md](CONTRIBUTING.md).

## Вручную

Всё, что делает ассистент, можно выполнить самостоятельно. Сначала на компьютере должны быть две вещи:

| Что нужно | Для чего |
|---|---|
| **Python 3** (любой 3.x) | Для инструментов. Команда venv ниже установит всё, что они импортируют. |
| **JDK с 17 по 22** (полный JDK, включая `jlink`) и **Android SDK platform 34** с **build-tools 34.0.0 или любой более новой 34.x** | Для сборки лаунчера. На JDK 23 и новее Gradle 8.9 не запускается. Сборка читает именно platform 34; более новая платформа её не заменяет. На macOS, если ничего из этого не установлено: `brew install openjdk@17 android-commandlinetools`, затем `sdkmanager "platforms;android-34" "build-tools;34.0.0"`. В Linux скрипт установки ищет SDK в `~/Android/Sdk`, а `java` — в вашем PATH. |

`tools/tv.py` работает с сетевым ADB на порту 5555. Если этот порт остаётся закрытым, а телевизор
предлагает отладку по Wi-Fi с кодом сопряжения (так делают Chromecast with Google TV и Google TV Streamer),
один раз выполните сопряжение штатным `adb`. Дальше можно либо выполнить `adb tcpip 5555`, чтобы открыть
порт (обычно он остаётся открытым только до перезагрузки телевизора), либо оставить его закрытым: укажите в
`TV_ADB_BINARY` тот же `adb`, а в `TV_HOST` — порт, который показывает экран отладки по Wi-Fi, и инструменты
будут работать с телевизором через сопряжённое подключение, а на 5555 ничего слушать не будет
([tools/native-adb.md](tools/native-adb.md)). В [разделе «Устранение неполадок»](docs/TROUBLESHOOTING.md#connecting)
описаны оба варианта вместе с шагами сопряжения.

```bash
python3 -m venv tools/venv && tools/venv/bin/pip install -r tools/requirements.txt
export TV_HOST=192.168.1.50                                   # IP-адрес вашего телевизора

tools/venv/bin/python -I tools/tv.py --probe                 # модель, версия Android, прошивка
tools/venv/bin/python -I tools/tv.py 'pm list packages'      # одна команда оболочки на телевизоре
tools/disable.sh examples/xiaomi-mi-tv-4a/debloat.txt        # применить список очистки
tools/restore.sh examples/xiaomi-mi-tv-4a/debloat.txt        # отменить его и вернуть штатный лаунчер
tools/venv/bin/python -I tools/check.py examples/xiaomi-mi-tv-4a/debloat.txt   # что отменило обновление прошивки
launcher/build-and-install.sh                                # собрать лаунчер и сделать его главным экраном (нужен export TV_HOST выше)
tools/theme.sh themes/aurora                                 # передать тему; --reset её убирает
tools/venv/bin/python -I tools/wallpaper_prep.py ~/Pictures/trip mytheme/wallpapers   # ваши фото, подогнанные по размеру и затемнённые для телевизора
```

| Инструмент | Что делает |
|---|---|
| [`tools/tv.py`](tools/tv.py) | ADB-клиент на чистом Python: оболочка, пакетные команды, push, pull, перезагрузка и снимки экрана, при необходимости с предварительным нажатием кнопок пульта. Работает там, где штатный `adb` заблокирован. Необязательный [бэкенд через сопряжённый ADB от Google](tools/native-adb.md) для зашифрованной отладки по Wi-Fi. |
| [`tools/docker-build.sh`](tools/docker-build.sh) | Собирает лаунчер или дополнение в Docker (JDK 17, Android SDK 34), так что на компьютере не нужно ничего, кроме Docker. Результат устанавливается с `SKIP_BUILD=1`. [Руководство](tools/docker-build.md). |
| [`tools/b64push.py`](tools/b64push.py) | Загружает большие файлы, например APK, кусками в base64 и проверяет контрольную сумму. |
| [`tools/relay.py`](tools/relay.py) | Пробрасывает локальный порт на порт ADB телевизора — для ассистентов, чья песочница не видит вашу сеть. Слушает только на этом компьютере. [Руководство](tools/relay.md). |
| [`tools/disable.sh`](tools/disable.sh), [`restore.sh`](tools/restore.sh) | Применяют или отменяют список очистки; отмена идёт по состоянию, записанному до изменений. |
| [`tools/recovery.py`](tools/recovery.py) | Создаёт запись, которая нужна `disable.sh`, чтобы отменить свои изменения, и выводит пакет команд для восстановления. |
| [`tools/check.py`](tools/check.py) | Сравнивает телевизор с применённым списком, чтобы увидеть, что отменило обновление прошивки; `--fix` возвращает всё обратно. |
| [`tools/match.py`](tools/match.py) | Читает сохранённый вывод `pm list packages` и для каждого пакета показывает, сколько списков в `examples/` его отключают, сколько держат закомментированным и какая заметка к нему встречается чаще всего; базовые пакеты Android помечаются как `never`. Работает офлайн и ничего не меняет (`tools/venv/bin/python -I tools/match.py packages.txt`). |
| [`tools/adb-closed.py`](tools/adb-closed.py) | Проверяет, что сетевой порт ADB телевизора закрыт после отключения отладки: код выхода 0, если телевизор отклоняет подключение, 1 — пока порт открыт, 2 — если никто не ответил или сама проверка не смогла выполниться. `nc` не нужен. |
| [`tools/philips-api.py`](tools/philips-api.py) | Только для Philips: проверяет, что API управления JointSpace, которым пользуется Home Assistant, по-прежнему отвечает, до и после очистки (`tools/venv/bin/python -I tools/philips-api.py <tv ip>`). Сначала порт 1926 по HTTPS, затем 1925; читает только то, что отвечает без сопряжения. |
| [`tools/privacy.py`](tools/privacy.py) | Проверяет телевизор на кандидатов, связанных с голосом, ACR и телеметрией, и выводит доказательства по каждому; `--write` превращает находки в список, который `disable.sh` и `restore.sh` уже понимают. |
| [`tools/theme.sh`](tools/theme.sh), [`theme_restart.py`](tools/theme_restart.py) | Передают папку из [`themes/`](themes/) в лаунчер и перезапускают главный экран. |
| [`tools/wallpaper_prep.py`](tools/wallpaper_prep.py) | Превращает папку ваших фотографий (JPEG, PNG, WebP, HEIC) в затемнённые JPEG 1280×720 размером до 300 КБ для папки `wallpapers/` темы. Нужен Pillow, а для HEIC ещё и pillow-heif (`tools/requirements-photos.txt`). Оригиналы не трогает. Как пользоваться: блок «Свои фотографии в качестве фона» в разделе [Лаунчер](#лаунчер). |
| [`tools/manage.py`](tools/manage.py) | Показывает все дополнения, темы и переключатели со снимками экрана и то, что уже стоит на телевизоре, и устанавливает или обновляет нужное, запуская собственный скрипт автора; `remove` удаляет пакет дополнения. |
| [`tools/bench.py`](tools/bench.py) | Замеряет лаунчер, который отвечает на HOME: задержку нажатий, насколько сдвинулся фокус, подтормаживающие кадры, холодный старт, возврат на главный экран, а также CPU и PSS, которые он тратит в простое. Ничего не меняет на телевизоре и записывает сырые данные по каждому нажатию в JSON; дополнительной установки не требует. |
| [`tools/trace.py`](tools/trace.py), [`trace_report.py`](tools/trace_report.py) | Записывают трассировки Perfetto для лаунчера (возврат на главный экран, холодный старт, D-pad) и показывают, на что уходит время — по каждому запуску и в сравнении «до» и «после». Необязательно: нужен [`requirements-perf.txt`](tools/requirements-perf.txt). [Руководство](tools/trace.md). |
| [`tools/flamechart.py`](tools/flamechart.py) | Рисует по этим трассировкам флейм-чарт «до/после» для pull request: по дорожке на поток на общей шкале времени, а работа, на которую нацелено изменение, — пурпурным с итоговой суммой. Необязательно, как и инструменты трассировки. [Руководство](tools/flamechart.md). |
| [`tools/screendiff.py`](tools/screendiff.py) | Попиксельно сравнивает снимки «до» и «после», не учитывая часы и всё, что вы замаскировали, и сохраняет пару с размытым названием вашей сети Wi-Fi. Необязательно, как и инструменты трассировки. [Руководство](tools/screendiff.md). |
| [`tools/race_calendar.py`](tools/race_calendar.py) | Записывает в тему календарь Формулы-1 этого сезона для режима гоночных выходных, по данным бесплатного API Jolpica. |
| [`launcher/build-and-install.sh`](launcher/build-and-install.sh) | Собирает урезанный релиз (около 602 КБ), устанавливает его, переключает главный экран и откатывается, если главный экран на него не перешёл. |

Скрипты никогда не оставляют телевизор без приложения главного экрана: они отключают только тот штатный
лаунчер, который узнают, и пропускают приложение главного экрана в списке, пока на HOME не начнёт отвечать
другой лаунчер. Ваши собственные списки могут лежать вне репозитория: пути к спискам считаются от папки, из
которой вы запускаете скрипт, а абсолютные пути тоже работают.

<details>
<summary><b>Windows (PowerShell)</b></summary>

У каждого скрипта рядом лежит двойник для PowerShell. Установите Python 3 и JDK с 17 по 22, а в SDK Manager
добавьте platform 34 и build-tools 34 (34.0.0 или любую более новую 34.x). Скрипт берёт `JAVA_HOME`, если тот
указывает на JDK из этого диапазона, а иначе — встроенный JDK Android Studio, если и он попадает в тот же
диапазон:

```powershell
python -m venv tools\venv; tools\venv\Scripts\python.exe -m pip install -r tools\requirements.txt
powershell -ExecutionPolicy Bypass -File launcher\build-and-install.ps1 -TvHost 192.168.1.50
powershell -ExecutionPolicy Bypass -File tools\disable.ps1 -TvHost 192.168.1.50 examples\xiaomi-mi-tv-4a\debloat.txt
powershell -ExecutionPolicy Bypass -File tools\restore.ps1 -TvHost 192.168.1.50 examples\xiaomi-mi-tv-4a\debloat.txt
powershell -ExecutionPolicy Bypass -File tools\theme.ps1 -TvHost 192.168.1.50 themes\aurora
```

Последние две строки — это откат и передача темы, то есть те же `tools/restore.sh` и `tools/theme.sh`, что в
разделах выше даны для bash. На Google TV откат возвращает и штатный лаунчер:
`-Stock com.google.android.apps.tv.launcherx`.

</details>

<details>
<summary><b>Как скрипты защищают главный экран</b></summary>

Скрипты установки спрашивают у телевизора, какой лаунчер владеет главным экраном, и отключают его, только если
узнают, — это пять лаунчеров из `KNOWN_STOCK_LAUNCHERS`: `com.google.android.tvlauncher`,
`com.google.android.apps.tv.launcherx`, `com.google.android.leanbacklauncher`, `com.mitv.tvhome` от Xiaomi
(PatchWall) и `com.droidlogic.mboxlauncher` от Amlogic (Next NEK7 производства MECOOL и другие приставки на
Droidlogic). Передайте `STOCK_LAUNCHER=<package>` (`-StockLauncher`), чтобы указать свой, или `none`, чтобы
его не трогать.

`tools/disable.sh` (`disable.ps1`) применяет то же правило, прежде чем что-либо отключить:

- Если в списке есть приложение, которое владеет главным экраном, а никакое другое приложение на телевизоре
  не отвечает на HOME, скрипт пропускает эту строку, объясняет почему и отключает остальной список. Поэтому
  список, применённый до передачи главного экрана, не может оставить телевизор без того, что запускать.
- Мастер настройки, приложения настроек, `FallbackHome` производителя и заводские тестовые приложения
  (`com.duokan.factorytest` у Xiaomi) тоже отвечают на HOME, но не считаются.
- На Google TV он также оставляет владельца, пока setupwraith отвечает на HOME и остаётся включённым (не
  внесён в список или сохранён ради сети Wi-Fi): setupwraith отвечает раньше установленного лаунчера, который
  ещё не стал главным экраном, и забрал бы главный экран себе.

Запустите тот же список ещё раз, когда `launcher/build-and-install.sh` сделает новый лаунчер главным экраном,
и эта строка тоже применится; `FORCE_HOME=1` (`$env:FORCE_HOME`) отключает его в любом случае.

</details>

## Микрофон и что о нём можно сказать

На вопрос «Какой из этих пакетов подслушивает?» нет честного ответа в одну строку: проверка разрешений
покажет пятьдесят системных пакетов с `RECORD_AUDIO`, которые ничего не записывают, а клиенты ACR видят
экран вообще без разрешения на звук. [`tools/privacy.py`](tools/privacy.py) сообщает то, что на самом деле
говорит телевизор, с доказательствами по каждому кандидату, связанному с голосом, ACR и телеметрией:
`TV_HOST=192.168.1.50 tools/venv/bin/python -I tools/privacy.py`, а `--write` превращает их в обычный
список очистки. Чего проверка не может — так это доказать намерение: почему, объясняет [docs/privacy.md](docs/privacy.md).

## Лаунчер

Небольшой нативный главный экран для Android TV: **около 602 КБ**, чистая Java, рассчитан на телевизоры
с 1 ГБ оперативной памяти. Без размытия, без видео, без разрешения на доступ к сети, без фоновых служб.
**Телевизору** нужен Android 8.0 (API 26) или новее — это `minSdk` в
[`launcher/app/build.gradle`](launcher/app/build.gradle); что остаётся на более старом телевизоре, описано в
[разделе «Устранение неполадок»](docs/TROUBLESHOOTING.md).

| Что | Как это работает |
|---|---|
| **Настройка** | Порядок дока, скрытые приложения, приложение эфирного ТВ, от 4 до 7 плиток в ряду, уменьшение анимации. Всё в [`config.xml`](launcher/app/src/main/res/values/config.xml) |
| **Настройки на телевизоре** | Удерживайте OK на «Настройках», чтобы открыть настройки лаунчера. Необязательный `launcher_settings_button` позволяет открывать их обычным нажатием; настройки телевизора остаются на странице настроек и на своей плитке. |
| **Темы** | Фон, обои и раскладка из `config.json`, который передаётся по Wi-Fi, без пересборки. В [`themes/`](themes/) их 35, включая встроенную `default/` |
| **32 языка** | Следует языку телевизора, с полностью зеркальной раскладкой справа налево для иврита |
| **Библиотека приложений** | Необязательно: просмотр всех установленных приложений и добавление или удаление ярлыков с главного экрана. Подробнее в [руководстве по библиотеке приложений](docs/app-library.md) |
| **Меню плитки** | Включено по умолчанию (`tile_menu`): удерживайте OK на плитке, чтобы получить «Добавить в док» (с `dock_row`), «Переместить» и «О приложении», а также «Убрать с главного экрана», если включена библиотека приложений. Если меню выключено, удержание OK открывает «О приложении» |
| **Карточки-модули** | Любое приложение на телевизоре может предложить свою плитку; каждую вы одобряете один раз. Подробнее в [`docs/modules.md`](docs/modules.md) |
| **Дополнения** | Необязательные приложения, которые подключаются как карточки-модули; лежат в [`addons/`](addons/) и никогда не встраиваются в лаунчер |
| **Заставка с часами** | Часы, плывущие над свечением, чтобы ничего не выгорало |
| **Кнопки пульта** | Кнопки входа, YouTube и шестерёнки продолжают работать после того, как штатный лаунчер отключён |

Темы, переключатели и дополнения вместе, со снимками экрана: [cleanyour.tv/addons](https://cleanyour.tv/addons).

**Подробнее:** в [docs/launcher.md](docs/launcher.md) — страница настроек лаунчера пункт за пунктом, смена
главного экрана по умолчанию, языки, кнопки пульта, заставка с часами, навигация и самостоятельная сборка.

<a id="your-own-photos-as-the-background"></a>
<details>
<summary><b>Свои фотографии в качестве фона</b></summary>

Тема может показывать за главным экраном сменяющиеся картинки из папки, без пересборки. В репозитории картинок
нет: вы приносите свои и сами решаете, что имеете право их показывать.

1. **Создайте папку темы.** Скопируйте понравившуюся тему из [папки с темами](themes/), например
   `themes/aurora`, в новую папку вроде `mytheme/` или начните с пустого `config.json`.
2. **Подготовьте фотографии.** Яркое фото на 12 Мп тяжело для телевизора с 1–2 ГБ памяти и забивает часы и
   плитки. `tools/wallpaper_prep.py` обрезает его по центру до 16:9, сохраняет JPEG 1280×720 размером до
   300 КБ и затемняет саму картинку, так что `wallpaper_dim` можно оставить на 0. Фото с телефона в HEIC тоже
   подходят. Оригиналы не трогаются. Pillow ставится в `tools/venv`, который создаётся в быстром старте, а не
   в системный Python, где нет ни этого пакета, ни (в Ubuntu) pip, которому разрешено его установить.

   ```bash
   tools/venv/bin/pip install -r tools/requirements-photos.txt
   tools/venv/bin/python -I tools/wallpaper_prep.py ~/Pictures/trip mytheme/wallpapers
   ```

   Параметры: `--brightness 0.25` (от 0.1 до 1.0), `--gradient 0.6` (дополнительное затемнение к доку),
   `--size 1280x720`, `--max-kb 300`.
3. **Настройте смену картинок** в `mytheme/config.json`:

   ```json
   { "wallpaper": true, "wallpaper_rotation_minutes": 1, "wallpaper_order": "shuffle", "wallpaper_dim": 0 }
   ```

   | Ключ | Примечания |
   |---|---|
   | `wallpaper_rotation_minutes` | Целые минуты, от 0 до 1440. **1 — самая быстрая смена.** `0` означает без смены, а дробное значение вроде `0.25` читается как `0` и тоже её останавливает. |
   | `wallpaper_order` | `shuffle` никогда не показывает одну и ту же картинку два раза подряд; `sequential` идёт по именам файлов. |
   | `wallpaper_dim` | Чёрное затемнение в процентах. Оставьте 0, если картинки уже затемнены. |
   | `dock_glass`, `dock_opacity` | Полоса дока из матового стекла (от 30 до 100%), чтобы картинка была видна за плитками. |
   | `greeting_name` | Имя после приветствия: «Добрый вечер, Саша». |
   | `show_stats`, `app_library`, `reduced_motion` | Строка статистики под часами, кнопка библиотеки приложений, более спокойная анимация для слабых GPU. |

4. **Передайте её на телевизор** (главный экран один раз перезапустится, а помощник для кнопки Home продолжит работать):

   ```bash
   tools/theme.sh mytheme            # Windows: tools\theme.ps1 -TvHost 192.168.1.50 mytheme
   ```

   На телевизоре в **Настройки лаунчера → Обои** можно выбрать одну картинку, **Нет** или **По умолчанию для
   темы** — тогда смена картинок возобновится.
5. **Уберите её** командой `tools/theme.sh --reset`.

Чего здесь нет: плавного перехода (картинка меняется резко), смены чаще раза в минуту, а заставка с часами
показывает только время и дату, но не фотографии. Без папки `wallpapers/` тема всё равно работает, а главный
экран остаётся однотонным. Пока картинка показывается на главном экране, она декодирована в память: около 4 МБ
при 1080p в 16-битном цвете по умолчанию и 8 МБ с `wallpaper_true_color` (см. [themes/README.md](themes/README.md)),
так что на телевизоре с 1 ГБ памяти держите картинки небольшими.

</details>

## Восстановление телевизора

Сохраните применённый список. Одна строка вернёт телевизор в прежнее состояние:

```bash
TV_HOST=192.168.1.50 tools/restore.sh examples/<your tv>/debloat.txt                                    # Android TV
TV_HOST=192.168.1.50 tools/restore.sh examples/<your tv>/debloat.txt com.google.android.apps.tv.launcherx  # Google TV
```

| Что | Как |
|---|---|
| **Сначала запись** | Прежде чем `tools/disable.sh` что-то изменит, он записывает, как выглядел телевизор, в `~/.cleanyourtv/`. |
| **Восстановление воспроизводит её** | Пакет, который вы отключили сами, остаётся отключённым, а главный экран возвращается к компоненту, который им владел. |
| **Лаунчер остаётся установленным** | Если он вам больше не нужен, удалите его в настройках телевизора: Настройки → Приложения. |
| **Нет компьютера?** | Если до телевизора не достучаться, пакеты можно снова включить на его собственной странице Настройки → Приложения. |

**Подробнее:** в [docs/restore.md](docs/restore.md) — что хранится в записи, когда важен аргумент со штатным
лаунчером и что происходит без записи.

## После обновления прошивки

Обновление устанавливается поверх очищенной системы: пакеты из списка возвращаются, главный экран снова
переходит к штатному лаунчеру, и появляются новые предустановленные приложения, которых нет ни в одном
списке. Снова откройте ADB, как в шаге 1 [быстрого старта](#быстрый-старт), затем сравните телевизор с
применённым списком; `--fix` вернёт всё обратно:

```bash
TV_HOST=192.168.1.50 tools/venv/bin/python -I tools/check.py examples/<your tv>/debloat.txt
```

**Подробнее:** в [docs/firmware-updates.md](docs/firmware-updates.md) — коды выхода, еженедельная проверка, что
именно меняет `--fix`, телевизоры, которые оставляют штатный лаунчер главным экраном, и списки, отключающие
средство обновления.

## Если что-то пошло не так

Полный список граблей, на которые мы наступили, — в [docs/TROUBLESHOOTING.md](docs/TROUBLESHOOTING.md). Три
самые важные:

- 🍎 **macOS пишет «No route to host», хотя порт открыт**: защита локальной сети не пускает приложение терминала в локальную подсеть, а разрешение выдаётся этому приложению, а не клиенту, поэтому штатный `adb` и `tools/tv.py` падают одинаково (замечено на macOS 26). Разрешите Terminal, iTerm2 или VS Code в Системные настройки → Конфиденциальность и безопасность → Локальная сеть, затем закройте приложение и откройте снова ([Устранение неполадок](docs/TROUBLESHOOTING.md#connecting)).
- ⚠️ **Отключайте штатный лаунчер только после того, как новый установлен и запущен**, иначе главный экран окажется у заводского тестового приложения. Скрипт установки соблюдает этот порядок за вас.
- 🔁 **На Google TV мастер настройки** (`com.google.android.tungsten.setupwraith`) может забрать главный экран и зациклить систему в падениях после отключения штатного лаунчера. Отключите и его и внесите в свой `debloat.txt`, чтобы восстановление его вернуло.
  - Но сначала проверьте `dumpsys wifi | grep -o 'cname=[^ ]*'`: если сеть Wi-Fi была сохранена во время первоначальной настройки, она принадлежит setupwraith, и его отключение удалит сеть (сначала заново подключитесь к ней в настройках; `tools/disable.sh` пропускает setupwraith, пока вы этого не сделаете).
  - На собственном Chromecast от Google и на Google TV Streamer это ещё и отключает трансляцию с телефона, см. [Устранение неполадок](docs/TROUBLESHOOTING.md).
  - Уже застряли? `tools/tv.py 'pm enable --user 0 com.google.android.apps.tv.launcherx'`. На некоторых телевизорах (замечено на TCL Smart TV Pro, Android 14) это необратимо: чтобы потом вернуться к этому лаунчеру, понадобится ADB, либо оставьте launcherx и используйте `stock_home_redirect`, см. [Устранение неполадок](docs/TROUBLESHOOTING.md#working-on-the-tv).

## Частые вопросы

<details>
<summary><b>Я не программирую, и у меня нет ноутбука. Можно ли всё равно это сделать?</b></summary>

Да. Независимые разработчики сделали на основе списков CleanYourTV бесплатные приложения с открытым кодом,
которые выполняют очистку по Wi-Fi без всякого агента для программирования. Каждое сначала показывает план,
только отключает приложения и может всё вернуть:

| Приложение | Для чего | Автор |
|---|---|---|
| [Clean Your TV app](https://github.com/udhaykumarbala/cleanyourtv-app) | Телефон на Android | [@udhaykumarbala](https://github.com/udhaykumarbala) |
| [Tellyscope](https://github.com/man15h/tellyscope) | Телефон на Android | [@man15h](https://github.com/man15h) |
| [TidyTV](https://github.com/jolan94/tidytv) | Телефон на Android, Google Play | [@jolan94](https://github.com/jolan94) |
| [CleanMyTV](https://github.com/wingedpanther/cleanmytv) | Mac и Windows | [@wingedpanther](https://github.com/wingedpanther) |

Эти приложения — независимые проекты, они не связаны с CleanYourTV или его мейнтейнером и не одобрены ими,
и каждое предоставляется «как есть» под собственной лицензией. О проблемах с приложением сообщайте в его
репозиторий. Подробнее на [cleanyour.tv/app](https://cleanyour.tv/app).

</details>

<details>
<summary><b>Это безопасно? Можно ли так превратить телевизор в кирпич?</b></summary>

Ничего не прошивается, не рутуется и не удаляется; пакеты отключаются в профиле пользователя. Риск в том,
чтобы отключить что-то, на что телевизор опирается, поэтому списки применяют небольшими партиями, держа
наготове скрипт восстановления. Собственная страница телевизора Настройки → Приложения может снова включить
пакеты даже без инструментов. Если телевизор перестал загружаться настолько, что до неё не добраться, путь
назад обычно один — сброс к заводским настройкам из меню восстановления.

Подробнее: [docs/faq.md](docs/faq.md#is-this-safe-can-it-brick-the-tv)

</details>

<details>
<summary><b>А как же обновления прошивки?</b></summary>

В большинстве списков средство обновления остаётся включённым, поэтому обновления прошивки приходят как
обычно. Некоторые списки отключают собственное средство обновления телевизора, и тогда обновление придёт,
только когда вы снова его включите. Когда обновление всё-таки ставится, оно ложится поверх очищенной системы,
так что какой-нибудь пакет возвращается, и вы запускаете скрипт ещё раз: см.
[После обновления прошивки](#после-обновления-прошивки).

</details>

<details>
<summary><b>Приложения не сломаются?</b></summary>

Стриминговые приложения по-прежнему обновляются через Play Store, который никто не трогает.
Лаунчер просто показывает то, что установлено, и запускает это через интенты, которые не меняются уже десять лет.

</details>

<details>
<summary><b>Как переставить приложения?</b></summary>

Удерживайте OK на **Настройках** (справа вверху) и выберите **Упорядочить приложения**. OK поднимает приложение,
стрелки его двигают, «Назад» ставит на место, а повторное «Назад» завершает. Если удерживать OK на плитке, там
тоже есть **Переместить** (`tile_menu`, включено по умолчанию): это приложение сразу поднимается. Подробнее:
[docs/launcher.md](docs/launcher.md#launcher-settings-and-the-default-home)

</details>

<details>
<summary><b>Можно ли сделать это для кого-то в другом доме?</b></summary>

Да, через приватное подключение [Tailscale](https://tailscale.com) вместо общей сети Wi-Fi: либо Tailscale на
их телевизоре, к которому вам дали доступ, либо компьютер или Apple TV у них дома, который маршрутизирует
трафик к телевизору. Но никогда не открывайте порт ADB на их роутере. Пошагово — в
[docs/REMOTE.md](docs/REMOTE.md).

</details>

<details>
<summary><b>Разве доступ по ADB — не дыра в безопасности?</b></summary>

Это одно явное нажатие «разрешить этому компьютеру» на телевизоре, как при разработке приложения для Android.
Сетевой ADB работает без шифрования на порту 5555, а на некоторых прошивках оболочку получает любое
устройство в локальной сети, поэтому закройте его, когда закончите:

1. На телевизоре: Для разработчиков → выключите **Отладку по USB**, **Отладку по сети/ADB** и
   **Отладку по Wi-Fi** — что из этого есть на вашем телевизоре — и отзовите авторизации отладки по USB.
2. Перезагрузите телевизор, затем со своего компьютера убедитесь, что порт закрылся:
   `python3 tools/adb-closed.py <tv ip>` должен сообщить, что порт закрыт.

Лаунчер работает и без отладки. Подробнее, в том числе как проверить собственный порт отладки по Wi-Fi:
[docs/faq.md](docs/faq.md#isnt-adb-access-a-security-hole)

</details>

<details>
<summary><b>А рекламу внутри приложений блокировать можно?</b></summary>

Частично — с помощью частного DNS-сервера Android (Android 9 и новее). Укажите в нём резолвер, блокирующий
рекламу, например [AdGuard DNS](https://adguard-dns.io), и рекламные и трекинговые домены во всех приложениях
перестанут резолвиться — во всей системе и с сохранением после перезагрузки. Цена: этот резолвер видит все
DNS-запросы телевизора, а рекламу в YouTube он не убирает.

Подробнее, с двумя командами и тем, как вернуть всё назад: [docs/faq.md](docs/faq.md#can-it-block-ads-inside-apps-too)

</details>

<details>
<summary><b>Есть ли в настройках самого телевизора переключатели, которые тоже стоит поменять?</b></summary>

Несколько, и ADB для них не нужен: рекламный идентификатор, «Местоположение», «Использование и диагностика»
(Usage & diagnostics) и «Поиск сетей всегда доступен» (Scanning always available), а также режим «Только приложения» там, где остаётся штатный лаунчер.
Переключите «Использование и диагностику» до очистки: на некоторых телевизорах её страница исчезает вместе с ней.

Подробнее, с путями для Google TV, Android TV и Fire OS:
[docs/faq.md](docs/faq.md#are-there-switches-in-the-tvs-own-settings-worth-flipping-too)

</details>

<details>
<summary><b>AirPlay?</b></summary>

Не из этого репозитория. Встроенный Chromecast для телефонов на Android остаётся. Для iPhone работает
[jqssun/android-airplay-server](https://github.com/jqssun/android-airplay-server); скрипт установки для него
есть в [PR #84](https://github.com/Gathin23/cleanyourtv/pull/84).

</details>

<details>
<summary><b>Можно просто скачать APK?</b></summary>

Соберите его скриптом в одну строку из раздела [Вручную](#вручную): это занимает минуту, и вы сами
контролируете, что попадает на ваш телевизор. Для этого нужны JDK и Android SDK, которые там названы. Готовых
бинарников нет.

</details>

## История

17 октября 2026 года я опубликовал [фото «до» и «после»](https://x.com/gathint/status/2111379569030939102)
телевизора моих родителей, который Claude Code почистил по Wi-Fi. Пост набрал 8,6 млн просмотров, люди стали
делать то же самое со своими телевизорами, и их ответы превратились в списки, которые лежат здесь: 170+
моделей телевизоров от 200+ участников за первые четыре дня. До 19-го числа репозиторий назывался
tv-vibehack; старые ссылки работают.

Через две недели он стал репозиторием №1 в трендах GitHub за неделю 19–25 октября, набрав больше 46 тыс. звёзд
и 5,7 тыс. форков, а также 1,4 млн просмотров и 260 тыс. клонов за 14 дней. К 20 ноября у него было 59 тыс. звёзд и 7,8 тыс. форков. Сейчас списки охватывают 529 моделей телевизоров от 145 брендов.
О проекте написали: 595 статей из 58 стран и 944 видео на YouTube и Bilibili, всё собрано в [docs/PRESS.md](docs/PRESS.md)
(данные на 23 ноября 2026 года).

## Участие в проекте

Самый полезный вклад — список очистки для вашего телевизора, чтобы следующему владельцу такой же модели не
пришлось искать всё заново. Формат и то, как мы просим тестировать, описаны в [CONTRIBUTING.md](CONTRIBUTING.md).
Помогаете через агента для программирования? [AGENTS.md](AGENTS.md) даёт ему те же правила.

| Как помочь | Что это значит |
|---|---|
| **Список очистки для вашего телевизора** | Самое полезное: следующий владелец такой же модели пропустит поиск лишнего. |
| **Лаунчер и промпт** | Улучшения лаунчера и более точные формулировки промпта тоже приветствуются. |
| **Сделали что-то на основе проекта?** | Лаунчер, порт, тему: добавьте это в [SHOWCASE.md](SHOWCASE.md), где уже собран 291 проект, разложенный по разделам — главные экраны, форки, дополнения, инструменты и другие платформы, — с указателем по брендам телевизоров. |

Люди, чья работа есть в этом репозитории:

<a href="https://github.com/Gathin23/cleanyourtv/graphs/contributors"><img src="https://contrib.rocks/image?repo=Gathin23/cleanyourtv&columns=16&max=400" alt="Участники"></a>

<details>
<summary><strong>История звёзд</strong></summary>

<a href="https://star-history.com/#Gathin23/cleanyourtv&Date"><img src="https://api.star-history.com/svg?repos=Gathin23/cleanyourtv&type=Date" alt="График истории звёзд" width="640"></a>

</details>

## Контакты

| По какому вопросу | Куда |
|---|---|
| **Вопросы о вашем телевизоре** | [GitHub Discussions](https://github.com/Gathin23/cleanyourtv/discussions) |
| **Пресса и запросы** | [hello@itsgathin.com](mailto:hello@itsgathin.com) |
| **Проблемы безопасности** | Сообщайте о них приватно через [вкладку Security](https://github.com/Gathin23/cleanyourtv/security), см. [`SECURITY.md`](SECURITY.md) |

## Правовая информация

- CleanYourTV — независимый проект с открытым исходным кодом. Он не связан ни с одним производителем
  телевизоров или платформой, не одобрен и не спонсируется ими. Названия брендов и моделей используются только
  для того, чтобы указать, на каком телевизоре проверялся список, и остаются товарными знаками их владельцев.
- Проект работает только через настройки, которые телевизор сам предлагает своему владельцу: параметры
  разработчика, отладку по ADB и собственную команду Android `pm disable-user` — тот же переключатель, что и
  Настройки > Приложения > Отключить. Он не получает root на телевизоре, не прошивает его, не обходит
  блокировки, DRM или защиту от копирования, а в репозитории нет программного обеспечения, прошивок или APK
  производителей.
- Ничего не удаляется, и `tools/restore.sh` возвращает всё на место. Вы запускаете это на собственном
  телевизоре на свой страх и риск, и изменение программного обеспечения телевизора может повлиять на гарантию
  или поддержку.
- Всё здесь предоставляется «как есть», без каких-либо гарантий, по лицензии MIT, указанной ниже.

## Лицензия

MIT, см. [`LICENSE`](LICENSE). Шрифт Outfit распространяется по лицензии SIL Open Font License, см.
`launcher/FONT-LICENSE-OFL.txt`.
