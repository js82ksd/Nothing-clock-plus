<div align="center">

# Nothing clock+

**Меняйте цвет часов на экране блокировки Nothing OS**

Xposed-модуль для LSPosed / Vector

[![Build](https://github.com/js82ksd/Nothing-clock-plus/actions/workflows/build.yml/badge.svg)](https://github.com/js82ksd/Nothing-clock-plus/actions/workflows/build.yml)
![Status](https://img.shields.io/badge/status-beta-D71921)
![Nothing OS](https://img.shields.io/badge/Nothing%20OS-4.1-000000)
![Android](https://img.shields.io/badge/Android-10%2B-3DDC84)
![Kotlin](https://img.shields.io/badge/Kotlin-7F52FF?logo=kotlin&logoColor=white)

**Русский** · [English](README.en.md)

</div>

---

> [!WARNING]
> Модуль в стадии **beta** и не связан с компанией Nothing Technology Limited. Используйте на свой риск.

## Возможности

- 🎨 Любой цвет: ползунки **R, G, B**, ввод **HEX-кода** и готовая палитра
- 👀 Предпросмотр точечными часами в выбранном цвете
- 🕐 Работает с разными стилями часов Nothing OS: точечным, сегментным, графическим и другими
- 📱 Красит часы в статус-баре
- ↩️ Возврат к стандартному цвету одной кнопкой
- ✨ Эффекты (экспериментально): градиент, контур, свечение, прозрачность и смена шрифта
- 🔄 Кнопка перезапуска SystemUI (нужен root)

## Требования

| Что нужно | Подробности |
|---|---|
| Телефон | Nothing с **Nothing OS 4.1** (на других версиях не проверялось, названия классов могут отличаться) |
| Root | Magisk, KernelSU или аналог |
| Фреймворк | **LSPosed** или **Vector** (форк LSPosed) |

## Установка

1. Скачайте `app-debug.apk` на странице [Releases](https://github.com/js82ksd/Nothing-clock-plus/releases) (последний релиз с пометкой *Pre-release*).
2. Установите APK.
3. Выдайте root-права **вручную** в менеджере root (Magisk, KernelSU и т. д.): откройте список приложений с доступом суперпользователя, найдите *Nothing clock+* и разрешите доступ. Запрос может не появиться сам. Root нужен только для кнопки перезапуска SystemUI.
4. Откройте **LSPosed / Vector → Модули**, включите *Nothing clock+* и отметьте область **System UI**.

## Использование

1. Откройте приложение *Nothing clock+*.
2. Выберите цвет ползунками, HEX-кодом или из палитры.
3. Нажмите **Применить**.
4. Нажмите **Перезапустить SystemUI** (нужен root) или заблокируйте и снова включите экран.

> [!NOTE]
> Цвет читается из настроек модуля не чаще раза в секунду. Новый цвет вступает в силу, когда часы перерисовываются или появляются на экране.

## Как это работает

Часы на экране блокировки Nothing OS рисует SystemUI собственными view (`com.nothing.systemui.shared.clocks.view.*`), а не обычным `TextView`, поэтому `setTextColor` не помогает.

Модуль хукает SystemUI и:

1. Находит view часов и перехватывает `drawClock` / `onDraw`.
2. На время отрисовки подменяет цвет у `Paint` часов (`Paint.setColor`).
3. Для стилей, где цифры нарисованы готовыми картинками (`Bitmap`), ставит цветовой фильтр `PorterDuffColorFilter` (режим `SRC_IN`).
4. После `refreshColor`, `onThemeChanged` и подобных методов перекрашивает вложенные текстовые view.

Настройки передаются из приложения в SystemUI через `XSharedPreferences` (поддерживается LSPosed / Vector).

## Решение проблем

Смотрите логи (на ПК с adb):

```bash
# Windows
adb logcat | findstr ClockColor

# Linux / macOS
adb logcat | grep ClockColor
```

| Строка в логе | Что значит |
|---|---|
| `loaded in SystemUI` | модуль загрузился в SystemUI |
| `clock view <класс>` | найден view часов |
| `draw hook active in <класс>, paints=N` | хук отрисовки работает, найдено N объектов `Paint` |
| `intercepted Paint.setColor ... / setColorFilter ...` | цвет успешно подменяется |

**Если цвет не меняется:**

- Проверьте, что модуль включён в LSPosed / Vector и отмечена область **System UI**.
- Перезапустите SystemUI или перезагрузите телефон после установки новой версии.
- Если кнопка «Перезапустить SystemUI» ничего не делает, проверьте, что приложению выдан root вручную (см. «Установка», шаг 3).
- Если для какого-то стиля нет строк `draw hook active`, откройте [issue](https://github.com/js82ksd/Nothing-clock-plus/issues) и приложите лог со строками `ClockColor`.

## Ограничения

- Названия внутренних классов Nothing OS могут меняться при обновлениях системы, и тогда часть стилей придётся доработать.
- Цвет не применяется мгновенно, пока часы не перерисуются.
- Некоторые стили могут красить не все элементы (например, дату или погоду).
- Эффекты зависят от того, как конкретный стиль рисует цифры. Если цифры нарисованы готовыми картинками, градиент, контур и шрифт не сработают, останется только цвет и прозрачность. Градиент отключает цветовой фильтр, поэтому для таких стилей его лучше не включать.

## Сборка из исходников

```bash
git clone https://github.com/js82ksd/Nothing-clock-plus.git
cd Nothing-clock-plus
./gradlew assembleDebug
```

APK появится в `app/build/outputs/apk/debug/`. Сборка также запускается автоматически через GitHub Actions.

## Лицензия

Подробности в файле [LICENSE](LICENSE).
