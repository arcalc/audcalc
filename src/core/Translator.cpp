#include "core/Translator.hpp"

#include <QAbstractButton>
#include <QAction>
#include <QApplication>
#include <QComboBox>
#include <QGroupBox>
#include <QHash>
#include <QHeaderView>
#include <QLabel>
#include <QLineEdit>
#include <QListWidget>
#include <QMenu>
#include <QTabWidget>
#include <QTreeWidget>
#include <QWidget>

#include <functional>
#include <utility>

#include "core/ConfigManager.hpp"

namespace audcalc {

namespace {

const QHash<QString, QString>& arabicMap()
{
    static const QHash<QString, QString> map = {
        {QStringLiteral("Playlist"), QString::fromUtf8("قائمة تشغيل")},
        {QStringLiteral("Search"), QString::fromUtf8("بحث")},
        {QStringLiteral("Now Playing"), QString::fromUtf8("قيد التشغيل")},
        {QStringLiteral("Queue"), QString::fromUtf8("قائمة التشغيل")},
        {QStringLiteral("Playlists"), QString::fromUtf8("قوائم التشغيل")},
        {QStringLiteral("History"), QString::fromUtf8("السجل")},
        {QStringLiteral("Downloads"), QString::fromUtf8("التنزيلات")},
        {QStringLiteral("Paste URL"), QString::fromUtf8("لصق رابط")},
        {QStringLiteral("Switch to light theme"), QString::fromUtf8("التبديل إلى السمة الفاتحة")},
        {QStringLiteral("Switch to dark theme"), QString::fromUtf8("التبديل إلى السمة الداكنة")},
        {QStringLiteral("Settings..."), QString::fromUtf8("الإعدادات...")},
        {QStringLiteral("Switch language / تبديل اللغة"), QString::fromUtf8("Switch language / تبديل اللغة")},
        {QStringLiteral("All"), QString::fromUtf8("الكل")},
        {QStringLiteral("OK"), QString::fromUtf8("موافق")},
        {QStringLiteral("Cancel"), QString::fromUtf8("إلغاء")},
        {QStringLiteral("&OK"), QString::fromUtf8("موافق")},
        {QStringLiteral("&Cancel"), QString::fromUtf8("إلغاء")},
        {QStringLiteral("Close"), QString::fromUtf8("إغلاق")},
        {QStringLiteral("Settings"), QString::fromUtf8("الإعدادات")},
        {QStringLiteral("Search YouTube, Spotify and SoundCloud"), QString::fromUtf8("ابحث في يوتيوب وسبوتيفاي وساوندكلاود")},
        {QStringLiteral("Paste link..."), QString::fromUtf8("لصق رابط...")},
        {QStringLiteral("Type a song, artist or paste a link to get started."), QString::fromUtf8("اكتب اسم أغنية أو فنان، أو الصق رابطاً للبدء.")},
        {QStringLiteral("Play now"), QString::fromUtf8("تشغيل الآن")},
        {QStringLiteral("Add to queue"), QString::fromUtf8("إضافة إلى القائمة")},
        {QStringLiteral("Save to playlist..."), QString::fromUtf8("حفظ في قائمة تشغيل...")},
        {QStringLiteral("Download offline"), QString::fromUtf8("تحميل")},
        {QStringLiteral("Title"), QString::fromUtf8("العنوان")},
        {QStringLiteral("Artist"), QString::fromUtf8("الفنان")},
        {QStringLiteral("Album"), QString::fromUtf8("الألبوم")},
        {QStringLiteral("Source"), QString::fromUtf8("المصدر")},
        {QStringLiteral("Time"), QString::fromUtf8("المدة")},
        {QStringLiteral("Download"), QString::fromUtf8("تحميل")},
        {QStringLiteral("Searching..."), QString::fromUtf8("جارٍ البحث...")},
        {QStringLiteral("Searching... %1 result(s) so far"), QString::fromUtf8("جارٍ البحث... %1 نتيجة حتى الآن")},
        {QStringLiteral("No results."), QString::fromUtf8("لا توجد نتائج.")},
        {QStringLiteral("%1 result(s)."), QString::fromUtf8("%1 نتيجة.")},
        {QStringLiteral("%1 is not configured (see Settings)."), QString::fromUtf8("%1 غير مُعدّ (راجع الإعدادات).")},
        {QStringLiteral("Paste link and download offline"), QString::fromUtf8("لصق رابط وتحميله")},
        {QStringLiteral("Paste a YouTube, SoundCloud or Spotify link"), QString::fromUtf8("الصق رابط يوتيوب أو ساوندكلاود أو سبوتيفاي")},
        {QStringLiteral("Load"), QString::fromUtf8("جلب")},
        {QStringLiteral("A single track or a whole playlist link works."), QString::fromUtf8("يعمل مع رابط مقطع واحد أو قائمة تشغيل كاملة.")},
        {QStringLiteral("Enter a link first."), QString::fromUtf8("أدخل رابطاً أولاً.")},
        {QStringLiteral("Loading link..."), QString::fromUtf8("جارٍ جلب الرابط...")},
        {QStringLiteral("%1: %2 item(s)"), QString::fromUtf8("%1: %2 عنصر")},
        {QStringLiteral("Link"), QString::fromUtf8("رابط")},
        {QStringLiteral("Added %1 item(s) to the queue."), QString::fromUtf8("تمت إضافة %1 عنصر إلى القائمة.")},
        {QStringLiteral("Started %1 download(s). Progress is shown on the Downloads page."), QString::fromUtf8("بدأ تحميل %1 عنصر. يظهر التقدم في صفحة التنزيلات.")},
        {QStringLiteral("Download Playlist"), QString::fromUtf8("تحميل القائمة بالكامل")},
        {QStringLiteral("Download Playlist..."), QString::fromUtf8("تحميل القائمة...")},
        {QStringLiteral("Spotify links need a client ID and secret in Settings."), QString::fromUtf8("روابط سبوتيفاي تحتاج إلى معرّف العميل والسر في الإعدادات.")},
        {QStringLiteral("Play"), QString::fromUtf8("تشغيل")},
        {QStringLiteral("New"), QString::fromUtf8("جديد")},
        {QStringLiteral("Rename"), QString::fromUtf8("إعادة تسمية")},
        {QStringLiteral("Delete"), QString::fromUtf8("حذف")},
        {QStringLiteral("Remove from playlist"), QString::fromUtf8("إزالة من القائمة")},
        {QStringLiteral("Clear history"), QString::fromUtf8("مسح السجل")},
        {QStringLiteral("%1 track(s)"), QString::fromUtf8("%1 مقطع")},
        {QStringLiteral("No playlists yet. Create one with New, or use \"Save to playlist\" in search."), QString::fromUtf8("لا توجد قوائم بعد. أنشئ واحدة بزر «جديد» أو استخدم «حفظ في قائمة تشغيل» من البحث.")},
        {QStringLiteral("Nothing played yet."), QString::fromUtf8("لم يتم تشغيل شيء بعد.")},
        {QStringLiteral("%1 recently played track(s)"), QString::fromUtf8("%1 مقطع تم تشغيله مؤخراً")},
        {QStringLiteral("New playlist"), QString::fromUtf8("قائمة تشغيل جديدة")},
        {QStringLiteral("Name:"), QString::fromUtf8("الاسم:")},
        {QStringLiteral("Rename playlist"), QString::fromUtf8("إعادة تسمية القائمة")},
        {QStringLiteral("Delete playlist"), QString::fromUtf8("حذف القائمة")},
        {QStringLiteral("Delete this playlist? The tracks themselves are not affected."), QString::fromUtf8("حذف هذه القائمة؟ لن تتأثر المقاطع نفسها.")},
        {QStringLiteral("Remove all entries from the listening history?"), QString::fromUtf8("إزالة كل العناصر من سجل الاستماع؟")},
        {QStringLiteral("Shuffle"), QString::fromUtf8("عشوائي")},
        {QStringLiteral("Repeat: off"), QString::fromUtf8("التكرار: إيقاف")},
        {QStringLiteral("Repeat: all"), QString::fromUtf8("التكرار: الكل")},
        {QStringLiteral("Repeat: one"), QString::fromUtf8("التكرار: مقطع واحد")},
        {QStringLiteral("Up"), QString::fromUtf8("أعلى")},
        {QStringLiteral("Down"), QString::fromUtf8("أسفل")},
        {QStringLiteral("Remove"), QString::fromUtf8("إزالة")},
        {QStringLiteral("Clear"), QString::fromUtf8("مسح")},
        {QStringLiteral("The queue is empty."), QString::fromUtf8("قائمة التشغيل فارغة.")},
        {QStringLiteral("%1 track(s), %2"), QString::fromUtf8("%1 مقطع، %2")},
        {QStringLiteral("Nothing playing"), QString::fromUtf8("لا يوجد تشغيل")},
        {QStringLiteral("Previous"), QString::fromUtf8("السابق")},
        {QStringLiteral("Next"), QString::fromUtf8("التالي")},
        {QStringLiteral("Pause"), QString::fromUtf8("إيقاف مؤقت")},
        {QStringLiteral("Loading..."), QString::fromUtf8("جارٍ التحميل...")},
        {QStringLiteral("Audio only"), QString::fromUtf8("صوت فقط")},
        {QStringLiteral("Video"), QString::fromUtf8("فيديو")},
        {QStringLiteral("Vol"), QString::fromUtf8("الصوت")},
        {QStringLiteral("Download Current"), QString::fromUtf8("تحميل الحالي")},
        {QStringLiteral("Queued"), QString::fromUtf8("أُضيف")},
        {QStringLiteral("Video mode. Click to go back to audio-only (Ctrl+Shift+V)."), QString::fromUtf8("وضع الفيديو. انقر للعودة إلى الصوت فقط (Ctrl+Shift+V).")},
        {QStringLiteral("Audio-only mode: no video is downloaded or decoded. Click to show video (Ctrl+Shift+V)."), QString::fromUtf8("وضع الصوت فقط: لا يتم تنزيل الفيديو ولا فك ترميزه. انقر لعرض الفيديو (Ctrl+Shift+V).")},
        {QStringLiteral("The current source has no video, so it plays audio only."), QString::fromUtf8("المصدر الحالي بلا فيديو، لذا يُشغَّل الصوت فقط.")},
        {QStringLiteral("This source has no video, so it plays audio only."), QString::fromUtf8("هذا المصدر بلا فيديو، لذا يُشغَّل الصوت فقط.")},
        {QStringLiteral("Download using the default format, or open the menu to pick a format"), QString::fromUtf8("التحميل بالصيغة الافتراضية، أو افتح القائمة لاختيار صيغة")},
        {QStringLiteral("Switch between audio-only and video"), QString::fromUtf8("التبديل بين الصوت فقط والفيديو")},
        {QStringLiteral("Nothing is playing."), QString::fromUtf8("لا يوجد شيء قيد التشغيل.")},
        {QStringLiteral("Audio: MP3 (320 kbps)"), QString::fromUtf8("صوت: MP3 بجودة 320 كيلوبت")},
        {QStringLiteral("Audio: M4A / AAC"), QString::fromUtf8("صوت: M4A / AAC")},
        {QStringLiteral("Audio: OPUS"), QString::fromUtf8("صوت: OPUS")},
        {QStringLiteral("Audio: FLAC"), QString::fromUtf8("صوت: FLAC")},
        {QStringLiteral("Video: 1080p MP4"), QString::fromUtf8("فيديو: MP4 بدقة 1080p")},
        {QStringLiteral("Video: 720p MP4"), QString::fromUtf8("فيديو: MP4 بدقة 720p")},
        {QStringLiteral("Video: 480p"), QString::fromUtf8("فيديو: 480p")},
        {QStringLiteral("Video: Best available"), QString::fromUtf8("فيديو: أفضل جودة متاحة")},
        {QStringLiteral("Open downloads folder"), QString::fromUtf8("فتح مجلد التنزيلات")},
        {QStringLiteral("Clear finished"), QString::fromUtf8("مسح المكتمل")},
        {QStringLiteral("Format"), QString::fromUtf8("الصيغة")},
        {QStringLiteral("Status"), QString::fromUtf8("الحالة")},
        {QStringLiteral("Progress"), QString::fromUtf8("التقدم")},
        {QStringLiteral("Speed"), QString::fromUtf8("السرعة")},
        {QStringLiteral("ETA"), QString::fromUtf8("المتبقي")},
        {QStringLiteral("Actions"), QString::fromUtf8("الإجراءات")},
        {QStringLiteral("Retry"), QString::fromUtf8("إعادة المحاولة")},
        {QStringLiteral("Open folder"), QString::fromUtf8("فتح المجلد")},
        {QStringLiteral("Cancel all"), QString::fromUtf8("إلغاء الكل")},
        {QStringLiteral("Downloading"), QString::fromUtf8("جارٍ التحميل")},
        {QStringLiteral("Processing..."), QString::fromUtf8("جارٍ المعالجة...")},
        {QStringLiteral("Done"), QString::fromUtf8("اكتمل")},
        {QStringLiteral("Failed"), QString::fromUtf8("فشل")},
        {QStringLiteral("Cancelled"), QString::fromUtf8("أُلغي")},
        {QStringLiteral("Playlist: %1 (%2/%3)"), QString::fromUtf8("قائمة: %1 (%2/%3)")},
        {QStringLiteral("Queued \"%1\" for download."), QString::fromUtf8("تمت إضافة «%1» إلى التنزيلات.")},
        {QStringLiteral("Queued %1 track(s) from \"%2\" for download."), QString::fromUtf8("تمت إضافة %1 مقطع من «%2» إلى التنزيلات.")},
        {QStringLiteral("Download failed for \"%1\": %2"), QString::fromUtf8("فشل تحميل «%1»: %2")},
        {QStringLiteral("Finished downloading \"%1\"."), QString::fromUtf8("اكتمل تحميل «%1».")},
        {QStringLiteral("The downloads folder could not be created."), QString::fromUtf8("تعذّر إنشاء مجلد التنزيلات.")},
        {QStringLiteral("Format:"), QString::fromUtf8("الصيغة:")},
        {QStringLiteral("Create a subfolder named after the playlist"), QString::fromUtf8("إنشاء مجلد فرعي باسم القائمة")},
        {QStringLiteral("Folder name:"), QString::fromUtf8("اسم المجلد:")},
        {QStringLiteral("Select all"), QString::fromUtf8("تحديد الكل")},
        {QStringLiteral("Select none"), QString::fromUtf8("إلغاء التحديد")},
        {QStringLiteral("Download %1 track(s)"), QString::fromUtf8("تحميل %1 مقطع")},
        {QStringLiteral("Tracks to download:"), QString::fromUtf8("المقاطع المراد تحميلها:")},
        {QStringLiteral("Saved %1 track(s) to \"%2\"."), QString::fromUtf8("تم حفظ %1 مقطع في «%2».")},
        {QStringLiteral("Could not save to the playlist."), QString::fromUtf8("تعذّر الحفظ في القائمة.")},
        {QStringLiteral("Save to playlist"), QString::fromUtf8("حفظ في قائمة تشغيل")},
        {QStringLiteral("Playlist:"), QString::fromUtf8("قائمة التشغيل:")},
        {QStringLiteral("New playlist..."), QString::fromUtf8("قائمة تشغيل جديدة...")},
        {QStringLiteral("libmpv could not start: "), QString::fromUtf8("تعذّر تشغيل libmpv: ")},
        {QStringLiteral("I understand"), QString::fromUtf8("فهمت")},
        {QStringLiteral("Finding a stream..."), QString::fromUtf8("جارٍ البحث عن بث...")},
        {QStringLiteral("Playing from %1"), QString::fromUtf8("التشغيل من %1")},
        {QStringLiteral("Playing from %1 (matched to the %2 track)"), QString::fromUtf8("التشغيل من %1 (مطابق لمقطع %2)")},
        {QStringLiteral("That stream failed, trying another source..."), QString::fromUtf8("فشل هذا البث، تجربة مصدر آخر...")},
        {QStringLiteral("Could not play \"%1\": %2"), QString::fromUtf8("تعذّر تشغيل «%1»: %2")},
        {QStringLiteral("No playable stream was returned."), QString::fromUtf8("لم يتم إرجاع أي بث قابل للتشغيل.")},
        {QStringLiteral("Appearance and playback"), QString::fromUtf8("المظهر والتشغيل")},
        {QStringLiteral("Theme:"), QString::fromUtf8("السمة:")},
        {QStringLiteral("Light (Warm Parchment and Antique Gold)"), QString::fromUtf8("فاتحة (رقّ دافئ وذهب عتيق)")},
        {QStringLiteral("Dark (Deep Navy and Cerulean)"), QString::fromUtf8("داكنة (كحلي عميق وأزرق سماوي)")},
        {QStringLiteral("Language:"), QString::fromUtf8("اللغة:")},
        {QStringLiteral("Playback mode:"), QString::fromUtf8("وضع التشغيل:")},
        {QStringLiteral("Audio only (default)"), QString::fromUtf8("صوت فقط (افتراضي)")},
        {QStringLiteral("Audio quality:"), QString::fromUtf8("جودة الصوت:")},
        {QStringLiteral("Best available"), QString::fromUtf8("أفضل جودة متاحة")},
        {QStringLiteral("High (up to 160 kbps)"), QString::fromUtf8("عالية (حتى 160 كيلوبت)")},
        {QStringLiteral("Medium (up to 128 kbps)"), QString::fromUtf8("متوسطة (حتى 128 كيلوبت)")},
        {QStringLiteral("Video quality:"), QString::fromUtf8("جودة الفيديو:")},
        {QStringLiteral("Tools and storage"), QString::fromUtf8("الأدوات والتخزين")},
        {QStringLiteral("Browse..."), QString::fromUtf8("استعراض...")},
        {QStringLiteral("Download folder:"), QString::fromUtf8("مجلد التنزيل:")},
        {QStringLiteral("Default download format:"), QString::fromUtf8("صيغة التحميل الافتراضية:")},
        {QStringLiteral("Spotify (search only; playback is matched to YouTube or SoundCloud)"), QString::fromUtf8("سبوتيفاي (للبحث فقط؛ يُطابَق التشغيل مع يوتيوب أو ساوندكلاود)")},
        {QStringLiteral("Client ID:"), QString::fromUtf8("معرّف العميل:")},
        {QStringLiteral("Client secret:"), QString::fromUtf8("سر العميل:")},
        {QStringLiteral("Access token:"), QString::fromUtf8("رمز الوصول:")},
        {QStringLiteral("Client ID from developer.spotify.com"), QString::fromUtf8("معرّف العميل من developer.spotify.com")},
        {QStringLiteral("Client secret"), QString::fromUtf8("سر العميل")},
        {QStringLiteral("Optional user access token"), QString::fromUtf8("رمز وصول المستخدم (اختياري)")},
        {QStringLiteral("Spotify Premium is not required. Leave the Spotify fields empty to search YouTube and SoundCloud only."), QString::fromUtf8("لا يلزم اشتراك سبوتيفاي بريميوم. اترك حقول سبوتيفاي فارغة للبحث في يوتيوب وساوندكلاود فقط.")},
        {QStringLiteral("About"), QString::fromUtf8("حول التطبيق")},
        {QStringLiteral("Important notice:"), QString::fromUtf8("تنبيه مهم:")},
        {QStringLiteral("Also changed by the Audio/Video button in the player bar (Ctrl+Shift+V)."), QString::fromUtf8("يتغير أيضاً بزر صوت/فيديو في شريط التشغيل (Ctrl+Shift+V).")},
        {QStringLiteral("Select the yt-dlp executable"), QString::fromUtf8("اختر ملف yt-dlp التنفيذي")},
        {QStringLiteral("Select the download folder"), QString::fromUtf8("اختر مجلد التنزيل")},
        {QStringLiteral("%1 tracks fetched, %2 duplicates removed."), QString::fromUtf8("تم جلب %1 مقطع، وإزالة %2 مكرر.")},
        {QStringLiteral("A newer version is available: %1"), QString::fromUtf8("يتوفر إصدار أحدث: %1")},
        {QStringLiteral("All required tools are installed."), QString::fromUtf8("جميع الأدوات المطلوبة مثبتة.")},
        {QStringLiteral("App Updates"), QString::fromUtf8("تحديث التطبيق")},
        {QStringLiteral("Available to Install"), QString::fromUtf8("متاحة للتثبيت")},
        {QStringLiteral("Check Dependencies"), QString::fromUtf8("فحص المتطلبات")},
        {QStringLiteral("Check for updates"), QString::fromUtf8("التحقق من التحديثات")},
        {QStringLiteral("Checking GitHub..."), QString::fromUtf8("جارٍ الاتصال بجيت هب...")},
        {QStringLiteral("Could not check for updates: %1"), QString::fromUtf8("تعذّر التحقق من التحديثات: %1")},
        {QStringLiteral("Could not install %1: %2"), QString::fromUtf8("تعذّر تثبيت %1: %2")},
        {QStringLiteral("Current version: %1"), QString::fromUtf8("الإصدار الحالي: %1")},
        {QStringLiteral("Delete Incomplete"), QString::fromUtf8("حذف التحميل غير المكتمل")},
        {QStringLiteral("Do not ask again at startup"), QString::fromUtf8("لا تسأل مرة أخرى عند بدء التشغيل")},
        {QStringLiteral("Fetch and merge"), QString::fromUtf8("جلب ودمج")},
        {QStringLiteral("Installed"), QString::fromUtf8("مثبّت")},
        {QStringLiteral("Installed %1."), QString::fromUtf8("تم تثبيت %1.")},
        {QStringLiteral("Installed Plugins & Tools"), QString::fromUtf8("الإضافات والأدوات المثبّتة")},
        {QStringLiteral("Installing system packages failed: %1"), QString::fromUtf8("فشل تثبيت حزم النظام: %1")},
        {QStringLiteral("Merge Playlists"), QString::fromUtf8("جلب ودمج قوائم التشغيل")},
        {QStringLiteral("Merged playlist"), QString::fromUtf8("قائمة مدمجة")},
        {QStringLiteral("Missing Tools"), QString::fromUtf8("أدوات ناقصة")},
        {QStringLiteral("No accounts or API keys are needed. Spotify links are read from public pages and matched to YouTube Music, YouTube or SoundCloud."), QString::fromUtf8("لا حاجة إلى حسابات أو مفاتيح API. تُقرأ روابط سبوتيفاي من الصفحات العامة وتُطابَق مع يوتيوب ميوزك أو يوتيوب أو ساوندكلاود.")},
        {QStringLiteral("Not installed"), QString::fromUtf8("غير مثبّت")},
        {QStringLiteral("Paste playlist links, one per line. YouTube, YouTube Music, SoundCloud and Spotify can be mixed."), QString::fromUtf8("الصق روابط قوائم التشغيل، رابطاً في كل سطر. يمكن خلط يوتيوب ويوتيوب ميوزك وساوندكلاود وسبوتيفاي.")},
        {QStringLiteral("Plugins & Tools"), QString::fromUtf8("الإضافات والأدوات")},
        {QStringLiteral("Save as playlist"), QString::fromUtf8("حفظ كقائمة تشغيل")},
        {QStringLiteral("Smart filter: hide results that say \"music\" or are mahraganat / mawwal"), QString::fromUtf8("المرشّح الذكي: إخفاء النتائج التي تحتوي على «موسيقى» أو المهرجانات / المواويل")},
        {QStringLiteral("System packages"), QString::fromUtf8("حزم النظام")},
        {QStringLiteral("System packages installed."), QString::fromUtf8("تم تثبيت حزم النظام.")},
        {QStringLiteral("The yt-dlp hook failed, trying a direct stream..."), QString::fromUtf8("فشل ربط yt-dlp، تجربة بث مباشر...")},
        {QStringLiteral("These system packages are missing: %1. Install them with pacman (you will be asked for your password)?"), QString::fromUtf8("حزم النظام التالية ناقصة: %1. هل تريد تثبيتها عبر pacman (سيُطلب منك كلمة المرور)؟")},
        {QStringLiteral("These tools are missing:"), QString::fromUtf8("الأدوات التالية ناقصة:")},
        {QStringLiteral("Titles that say \"without music\" (for example: بدون موسيقى) are always shown."), QString::fromUtf8("العناوين التي تقول «بدون موسيقى» تظهر دائماً.")},
        {QStringLiteral("Tools are downloaded from their official GitHub releases into audcalc's own folder. No administrator rights are needed."), QString::fromUtf8("تُنزَّل الأدوات من إصداراتها الرسمية على جيت هب إلى مجلد audcalc الخاص. لا حاجة إلى صلاحيات المسؤول.")},
        {QStringLiteral("Update"), QString::fromUtf8("تحديث")},
        {QStringLiteral("Update Now"), QString::fromUtf8("تحديث الآن")},
        {QStringLiteral("Use your package manager"), QString::fromUtf8("استخدم مدير الحزم")},
        {QStringLiteral("audcalc can download them into its own folder (no administrator rights needed). Download now?"), QString::fromUtf8("يمكن لـ audcalc تنزيلها في مجلده الخاص (دون صلاحيات المسؤول). هل تريد التنزيل الآن؟")},
        {QStringLiteral("audcalc is up to date (latest: %1)."), QString::fromUtf8("audcalc محدّث (الأحدث: %1).")},
        {QStringLiteral("audcalc will close and the updater will run in a terminal window. Continue?"), QString::fromUtf8("سيُغلق audcalc ويعمل المحدّث في نافذة طرفية. هل تريد المتابعة؟")},
        {QStringLiteral("required"), QString::fromUtf8("مطلوب")},
        {QStringLiteral("All Sources"), QString::fromUtf8("كل المصادر")},
        {QStringLiteral("General"), QString::fromUtf8("عام")},
        {QStringLiteral("Preamp"), QString::fromUtf8("المضخم المسبق")},
        {QStringLiteral("Rock"), QString::fromUtf8("روك")},
        {QStringLiteral("Pop"), QString::fromUtf8("بوب")},
        {QStringLiteral("Classical"), QString::fromUtf8("كلاسيكي")},
        {QStringLiteral("Night Mode"), QString::fromUtf8("الوضع الليلي")},
        {QStringLiteral("Keyboard Shortcuts"), QString::fromUtf8("اختصارات لوحة المفاتيح")},
        {QStringLiteral("Reconnecting..."), QString::fromUtf8("جاري إعادة الاتصال...")},
        {QStringLiteral("Media is unavailable, private, or geo-blocked."), QString::fromUtf8("المحتوى غير متاح أو خاص أو محجوب جغرافياً.")},
        {QStringLiteral("Remove from search history"), QString::fromUtf8("إزالة من سجل البحث")},
        {QStringLiteral("Download folder is not writable."), QString::fromUtf8("مجلد التنزيل غير قابل للكتابة.")},
        {QStringLiteral("Critically low disk space (< 50 MB) in download folder."), QString::fromUtf8("مساحة القرص منخفضة جداً (أقل من 50 ميجابايت) في مجلد التنزيل.")},
        {QStringLiteral("Music content is blocked and cannot be displayed or played."), QString::fromUtf8("محتوى الموسيقى محظور إجبارياً ولا يمكن عرضه أو تشغيله.")},
        {QStringLiteral("Favorites"), QString::fromUtf8("المفضلة")},
        {QStringLiteral("Add to Favorites"), QString::fromUtf8("إضافة إلى المفضلة")},
        {QStringLiteral("Remove from Favorites"), QString::fromUtf8("إزالة من المفضلة")},
        {QStringLiteral("Toggle Favorite"), QString::fromUtf8("تبديل المفضلة")},
        {QStringLiteral("Play next"), QString::fromUtf8("تشغيل تالياً")},
        {QStringLiteral("Download Audio / Video"), QString::fromUtf8("تنزيل صوت / فيديو")},
        {QStringLiteral("Search Same Artist"), QString::fromUtf8("البحث عن نفس الفنان")},
        {QStringLiteral("Copy Track URL"), QString::fromUtf8("نسخ رابط المقطع")},
        {QStringLiteral("Clear history"), QString::fromUtf8("مسح السجل")},
        {QStringLiteral("Clear search history"), QString::fromUtf8("مسح سجل البحث")},
        {QStringLiteral("All durations"), QString::fromUtf8("كل المدد")},
        {QStringLiteral("Short (< 4 min)"), QString::fromUtf8("قصير (أقل من 4 دقائق)")},
        {QStringLiteral("Medium (4-20 min)"), QString::fromUtf8("متوسط (4-20 دقيقة)")},
        {QStringLiteral("Long (> 20 min)"), QString::fromUtf8("طويل (أكثر من 20 دقيقة)")},
        {QStringLiteral("Sort: Relevance"), QString::fromUtf8("الترتيب: الصلة")},
        {QStringLiteral("Sort: Duration"), QString::fromUtf8("الترتيب: المدة")},
        {QStringLiteral("Sort: Source"), QString::fromUtf8("الترتيب: المصدر")},
        {QStringLiteral("Graphic Equalizer"), QString::fromUtf8("معادل الصوت")},
        {QStringLiteral("Graphic Equalizer (Ctrl+E)"), QString::fromUtf8("معادل الصوت (Ctrl+E)")},
        {QStringLiteral("Open Graphic Equalizer..."), QString::fromUtf8("فتح معادل الصوت...")},
        {QStringLiteral("Equalizer:"), QString::fromUtf8("معادل الصوت:")},
        {QStringLiteral("Preset:"), QString::fromUtf8("الإعداد المسبق:")},
        {QStringLiteral("Reset"), QString::fromUtf8("إعادة تعيين")},
        {QStringLiteral("Flat"), QString::fromUtf8("مسطّح")},
        {QStringLiteral("Vocal / Speech Clarity"), QString::fromUtf8("وضوح الصوت والكلام")},
        {QStringLiteral("Bass Boost"), QString::fromUtf8("تعزيز الجهير")},
        {QStringLiteral("Acoustic"), QString::fromUtf8("صوتي طبيعي")},
        {QStringLiteral("Treble Boost"), QString::fromUtf8("تعزيز الحدة")},
        {QStringLiteral("Custom"), QString::fromUtf8("مخصص")},
        {QStringLiteral("Normalize volume across sources (loudnorm)"), QString::fromUtf8("موازنة مستوى الصوت عبر المصادر (loudnorm)")},
        {QStringLiteral("Minimize to system tray on close"), QString::fromUtf8("تصغير إلى شريط النظام عند الإغلاق")},
        {QStringLiteral("Spotify (optional API keys)"), QString::fromUtf8("سبوتيفاي (مفاتيح API اختيارية)")},
        {QStringLiteral("Playback speed"), QString::fromUtf8("سرعة التشغيل")},
        {QStringLiteral("Sleep"), QString::fromUtf8("النوم")},
        {QStringLiteral("Sleep Timer"), QString::fromUtf8("مؤقت النوم")},
        {QStringLiteral("%1 min"), QString::fromUtf8("%1 دقيقة")},
        {QStringLiteral("End of current track"), QString::fromUtf8("نهاية المقطع الحالي")},
        {QStringLiteral("Custom minutes..."), QString::fromUtf8("دقائق مخصصة...")},
        {QStringLiteral("Minutes:"), QString::fromUtf8("الدقائق:")},
        {QStringLiteral("Cancel Sleep Timer"), QString::fromUtf8("إلغاء مؤقت النوم")},
        {QStringLiteral("Sleep: Track end"), QString::fromUtf8("النوم: نهاية المقطع")},
        {QStringLiteral("Sleep timer finished; playback paused."), QString::fromUtf8("انتهى مؤقت النوم؛ تم إيقاف التشغيل مؤقتاً.")},
        {QStringLiteral("Mini"), QString::fromUtf8("مصغّر")},
        {QStringLiteral("Compact Mini-Player (Ctrl+M)"), QString::fromUtf8("وضع المشغل المصغر (Ctrl+M)")},
        {QStringLiteral("Mute / Unmute (M)"), QString::fromUtf8("كتم / إلغاء الكتم (M)")},
        {QStringLiteral("Local / Offline"), QString::fromUtf8("محلي / بدون إنترنت")},
        {QStringLiteral("Playing local offline file"), QString::fromUtf8("تشغيل من الملف المحلي المحفوظ")},
        {QStringLiteral("Set A"), QString::fromUtf8("تعيين A")},
        {QStringLiteral("Set B"), QString::fromUtf8("تعيين B")},
        {QStringLiteral("Clear A-B"), QString::fromUtf8("مسح A-B")},
        {QStringLiteral("A-B Loop: %1 - %2"), QString::fromUtf8("تكرار A-B: %1 - %2")},
        {QStringLiteral("Lyrics / Captions"), QString::fromUtf8("الكلمات / الترجمة")},
        {QStringLiteral("Load Lyrics / Captions"), QString::fromUtf8("تحميل الكلمات / الترجمة")},
        {QStringLiteral("Loading lyrics and captions..."), QString::fromUtf8("جارٍ تحميل الكلمات والترجمة...")},
        {QStringLiteral("Listening Statistics"), QString::fromUtf8("إحصائيات الاستماع")},
        {QStringLiteral("Import..."), QString::fromUtf8("استيراد...")},
        {QStringLiteral("Export..."), QString::fromUtf8("تصدير...")},
        {QStringLiteral("Import .m3u8 / .json file..."), QString::fromUtf8("استيراد ملف .m3u8 / .json...")},
        {QStringLiteral("Import from Playlist URL..."), QString::fromUtf8("استيراد من رابط قائمة تشغيل...")},
        {QStringLiteral("Import Playlist"), QString::fromUtf8("استيراد قائمة تشغيل")},
        {QStringLiteral("Export Playlist"), QString::fromUtf8("تصدير قائمة التشغيل")},
        {QStringLiteral("Show / Hide"), QString::fromUtf8("إظهار / إخفاء")},
        {QStringLiteral("Play / Pause"), QString::fromUtf8("تشغيل / إيقاف مؤقت")},
        {QStringLiteral("Quit"), QString::fromUtf8("خروج")},
        {QStringLiteral("Next theme (%1)"), QString::fromUtf8("السمة التالية (%1)")},
        {QStringLiteral("Cycle through built-in and custom themes"), QString::fromUtf8("التبديل بين السمات المدمجة والمخصصة")},
    };
    return map;
}

// Remembers the English source text of a property so it can be translated in either
// direction. If the application changed the text since the last pass, the new text
// becomes the source.
void apply(QObject* obj, const QString& key, const QString& current,
           const std::function<void(const QString&)>& setter, const Translator& translator)
{
    const QByteArray srcName = QByteArray("_q_i18n_src_") + key.toUtf8();
    const QByteArray outName = QByteArray("_q_i18n_out_") + key.toUtf8();
    QString src = obj->property(srcName.constData()).toString();
    const QString out = obj->property(outName.constData()).toString();
    if (src.isEmpty() || current != out) {
        src = current;
    }
    if (src.isEmpty()) {
        return;
    }
    const QString translated = translator.translate(src);
    if (translated != current) {
        setter(translated);
    }
    obj->setProperty(srcName.constData(), src);
    obj->setProperty(outName.constData(), translated);
}

} // namespace

Translator& Translator::instance()
{
    static Translator* inst = new Translator(QCoreApplication::instance());
    return *inst;
}

Translator::Translator(QObject* parent)
    : QObject(parent)
{
}

QString Translator::translate(const QString& english) const
{
    if (!isArabic()) {
        return english;
    }
    const auto it = arabicMap().constFind(english);
    return it != arabicMap().constEnd() ? it.value() : english;
}

void Translator::setLanguage(const QString& language)
{
    const QString lang = language == QLatin1String("ar") ? QStringLiteral("ar") : QStringLiteral("en");
    if (lang == m_language) {
        return;
    }
    m_language = lang;
    ConfigManager& cfg = ConfigManager::instance();
    cfg.setLanguage(lang);
    cfg.save();
    QApplication::setLayoutDirection(isArabic() ? Qt::RightToLeft : Qt::LeftToRight);
    emit languageChanged();
}

void Translator::retranslate(QWidget* root) const
{
    if (!root) {
        return;
    }
    QList<QWidget*> widgets = root->findChildren<QWidget*>();
    widgets.prepend(root);

    for (QWidget* w : std::as_const(widgets)) {
        if (w->isWindow()) {
            apply(w, QStringLiteral("title"), w->windowTitle(),
                  [w](const QString& s) { w->setWindowTitle(s); }, *this);
        }
        apply(w, QStringLiteral("tip"), w->toolTip(), [w](const QString& s) { w->setToolTip(s); }, *this);

        if (auto* label = qobject_cast<QLabel*>(w)) {
            apply(label, QStringLiteral("text"), label->text(), [label](const QString& s) { label->setText(s); }, *this);
        } else if (auto* button = qobject_cast<QAbstractButton*>(w)) {
            apply(button, QStringLiteral("text"), button->text(), [button](const QString& s) { button->setText(s); }, *this);
        } else if (auto* group = qobject_cast<QGroupBox*>(w)) {
            apply(group, QStringLiteral("text"), group->title(), [group](const QString& s) { group->setTitle(s); }, *this);
        } else if (auto* edit = qobject_cast<QLineEdit*>(w)) {
            apply(edit, QStringLiteral("ph"), edit->placeholderText(),
                  [edit](const QString& s) { edit->setPlaceholderText(s); }, *this);
        } else if (auto* combo = qobject_cast<QComboBox*>(w)) {
            for (int i = 0; i < combo->count(); ++i) {
                apply(combo, QStringLiteral("item%1").arg(i), combo->itemText(i),
                      [combo, i](const QString& s) { combo->setItemText(i, s); }, *this);
            }
        } else if (auto* tree = qobject_cast<QTreeWidget*>(w)) {
            QTreeWidgetItem* header = tree->headerItem();
            for (int c = 0; header && c < tree->columnCount(); ++c) {
                apply(tree, QStringLiteral("hdr%1").arg(c), header->text(c),
                      [header, c](const QString& s) { header->setText(c, s); }, *this);
            }
        } else if (auto* list = qobject_cast<QListWidget*>(w)) {
            if (list->objectName() == QLatin1String("sidebar")) {
                for (int i = 0; i < list->count(); ++i) {
                    QListWidgetItem* item = list->item(i);
                    apply(list, QStringLiteral("row%1").arg(i), item->text(),
                          [item](const QString& s) { item->setText(s); }, *this);
                }
            }
        } else if (auto* tabs = qobject_cast<QTabWidget*>(w)) {
            for (int i = 0; i < tabs->count(); ++i) {
                apply(tabs, QStringLiteral("tab%1").arg(i), tabs->tabText(i),
                      [tabs, i](const QString& text) { tabs->setTabText(i, text); }, *this);
            }
        } else if (auto* menu = qobject_cast<QMenu*>(w)) {
            const QList<QAction*> actions = menu->actions();
            for (QAction* action : actions) {
                apply(action, QStringLiteral("text"), action->text(),
                      [action](const QString& s) { action->setText(s); }, *this);
            }
        }
    }
}

} // namespace audcalc
