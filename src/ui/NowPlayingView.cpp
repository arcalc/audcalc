#include "ui/NowPlayingView.hpp"

#include <QColor>
#include <QLabel>
#include <QHBoxLayout>
#include <QPainter>
#include <QPlainTextEdit>
#include <QPushButton>
#include <QStackedLayout>
#include <QTimer>
#include <QVBoxLayout>

#include <cmath>

#include "core/ConfigManager.hpp"
#include "core/ThemeManager.h"
#include "engine/YtDlpEngine.hpp"
#include "ui/UiUtils.hpp"
#include "core/Translator.hpp"
#include "ui/DownloadButton.hpp"
#include "engine/MpvVideoWidget.hpp"
#include "ui/CoverLoader.hpp"

namespace audcalc {

// Decorative animated bars shown while audio plays.
class VisualizerWidget : public QWidget {
public:
    explicit VisualizerWidget(QWidget* parent = nullptr)
        : QWidget(parent)
    {
        setMinimumHeight(110);
        m_timer.setInterval(60);
        connect(&m_timer, &QTimer::timeout, this, [this]() {
            m_phase += 0.22;
            update();
        });
    }

    void setActive(bool active)
    {
        m_active = active;
        if (active) {
            m_timer.start();
        } else {
            m_timer.stop();
            update();
        }
    }

    void setColor(const QColor& color)
    {
        m_color = color;
        update();
    }

protected:
    void paintEvent(QPaintEvent*) override
    {
        QPainter p(this);
        p.setRenderHint(QPainter::Antialiasing);
        constexpr int bars = 40;
        const double slot = static_cast<double>(width()) / bars;
        const double barWidth = slot * 0.62;
        QColor c = m_color;
        for (int i = 0; i < bars; ++i) {
            const double wave = std::fabs(std::sin(m_phase + i * 0.47) * std::cos(m_phase * 0.63 + i * 0.21));
            const double level = m_active ? 0.12 + 0.88 * wave : 0.08;
            const double h = level * height();
            c.setAlphaF(m_active ? 0.35 + 0.65 * level : 0.25);
            p.setPen(Qt::NoPen);
            p.setBrush(c);
            p.drawRoundedRect(QRectF(i * slot + (slot - barWidth) / 2.0, height() - h, barWidth, h), 2.0, 2.0);
        }
    }

private:
    QTimer m_timer;
    bool   m_active = false;
    double m_phase = 0.0;
    QColor m_color = QColor(0x7A, 0x5C, 0x14);
};

NowPlayingView::NowPlayingView(MpvEngine* engine, YtDlpEngine* ytdlp, QWidget* parent)
    : QWidget(parent)
    , m_engine(engine)
    , m_ytdlp(ytdlp)
{
    m_stack = new QStackedLayout(this);
    m_stack->setContentsMargins(0, 0, 0, 0);

    // Audio page.
    m_audioPage = new QWidget(this);
    auto* col = new QVBoxLayout(m_audioPage);
    col->setContentsMargins(24, 24, 24, 24);
    col->setSpacing(6);
    col->addStretch(1);

    m_cover = new QLabel(m_audioPage);
    m_cover->setObjectName(QStringLiteral("bigCover"));
    m_cover->setFixedSize(320, 320);
    m_cover->setAlignment(Qt::AlignCenter);
    col->addWidget(m_cover, 0, Qt::AlignHCenter);
    col->addSpacing(10);

    m_title = new QLabel(QStringLiteral("Nothing playing"), m_audioPage);
    m_title->setObjectName(QStringLiteral("nowTitle"));
    m_title->setAlignment(Qt::AlignCenter);
    m_title->setWordWrap(true);
    m_artist = new QLabel(m_audioPage);
    m_artist->setObjectName(QStringLiteral("nowArtist"));
    m_artist->setAlignment(Qt::AlignCenter);
    m_album = new QLabel(m_audioPage);
    m_album->setObjectName(QStringLiteral("trackSubtitle"));
    m_album->setAlignment(Qt::AlignCenter);
    m_source = new QLabel(m_audioPage);
    m_source->setObjectName(QStringLiteral("sourceInfo"));
    m_source->setAlignment(Qt::AlignCenter);
    m_note = new QLabel(m_audioPage);
    m_note->setObjectName(QStringLiteral("statusLabel"));
    m_note->setAlignment(Qt::AlignCenter);
    m_note->setWordWrap(true);
    col->addWidget(m_title);
    col->addWidget(m_artist);
    col->addWidget(m_album);
    col->addWidget(m_source);
    col->addWidget(m_note);
    auto* actionRow = new QHBoxLayout;
    actionRow->setSpacing(6);
    actionRow->addStretch(1);
    m_download = new DownloadButton("Download Current", m_audioPage);
    m_loopAButton = new QPushButton(i18n("Set A"), m_audioPage);
    m_loopBButton = new QPushButton(i18n("Set B"), m_audioPage);
    m_loopClearButton = new QPushButton(i18n("Clear A-B"), m_audioPage);
    m_lyricsToggle = new QPushButton(i18n("Lyrics / Captions"), m_audioPage);
    m_lyricsToggle->setCheckable(true);
    actionRow->addWidget(m_download);
    actionRow->addWidget(m_loopAButton);
    actionRow->addWidget(m_loopBButton);
    actionRow->addWidget(m_loopClearButton);
    actionRow->addWidget(m_lyricsToggle);
    actionRow->addStretch(1);

    m_loopLabel = new QLabel(m_audioPage);
    m_loopLabel->setObjectName(QStringLiteral("statusLabel"));
    m_loopLabel->setAlignment(Qt::AlignCenter);

    col->addSpacing(8);
    col->addLayout(actionRow);
    col->addWidget(m_loopLabel);

    m_lyricsPanel = new QWidget(m_audioPage);
    auto* lyricsLayout = new QVBoxLayout(m_lyricsPanel);
    lyricsLayout->setContentsMargins(0, 6, 0, 0);
    lyricsLayout->setSpacing(4);
    auto* lyricsBar = new QHBoxLayout;
    m_lyricsFetch = new QPushButton(i18n("Load Lyrics / Captions"), m_lyricsPanel);
    m_lyricsSmaller = new QPushButton(QStringLiteral("A-"), m_lyricsPanel);
    m_lyricsLarger = new QPushButton(QStringLiteral("A+"), m_lyricsPanel);
    lyricsBar->addWidget(m_lyricsFetch);
    lyricsBar->addStretch(1);
    lyricsBar->addWidget(m_lyricsSmaller);
    lyricsBar->addWidget(m_lyricsLarger);
    m_lyricsText = new QPlainTextEdit(m_lyricsPanel);
    m_lyricsText->setReadOnly(true);
    m_lyricsText->setMaximumHeight(170);
    m_lyricsText->setPlaceholderText(i18n("Click 'Load Lyrics / Captions' to fetch subtitles or description."));
    lyricsLayout->addLayout(lyricsBar);
    lyricsLayout->addWidget(m_lyricsText);
    m_lyricsPanel->setVisible(false);
    col->addWidget(m_lyricsPanel);

    connect(m_download, &DownloadButton::formatChosen, this, &NowPlayingView::downloadRequested);
    connect(m_loopAButton, &QPushButton::clicked, this, [this]() {
        if (m_engine) {
            m_engine->setLoopA(m_engine->positionMs());
        }
    });
    connect(m_loopBButton, &QPushButton::clicked, this, [this]() {
        if (m_engine) {
            m_engine->setLoopB(m_engine->positionMs());
        }
    });
    connect(m_loopClearButton, &QPushButton::clicked, this, [this]() {
        if (m_engine) {
            m_engine->clearLoopAB();
        }
    });
    if (m_engine) {
        connect(m_engine, &MpvEngine::loopABChanged, this, &NowPlayingView::updateLoopLabel);
    }
    connect(m_lyricsToggle, &QPushButton::toggled, m_lyricsPanel, &QWidget::setVisible);
    connect(m_lyricsFetch, &QPushButton::clicked, this, [this]() { fetchLyrics(); });
    connect(m_lyricsSmaller, &QPushButton::clicked, this, [this]() {
        const int sz = ConfigManager::instance().lyricsFontSize() - 1;
        ConfigManager::instance().setLyricsFontSize(sz);
        ConfigManager::instance().save();
        applyLyricsFontSize(ConfigManager::instance().lyricsFontSize());
    });
    connect(m_lyricsLarger, &QPushButton::clicked, this, [this]() {
        const int sz = ConfigManager::instance().lyricsFontSize() + 1;
        ConfigManager::instance().setLyricsFontSize(sz);
        ConfigManager::instance().save();
        applyLyricsFontSize(ConfigManager::instance().lyricsFontSize());
    });
    applyLyricsFontSize(ConfigManager::instance().lyricsFontSize());
    col->addStretch(1);

    m_visualizer = new VisualizerWidget(m_audioPage);
    col->addWidget(m_visualizer);

    // Audio-only is the default: the libmpv video surface (an OpenGL widget) is created
    // lazily the first time Video mode is shown, so audio-only use never touches OpenGL.
    m_stack->addWidget(m_audioPage);
    m_stack->setCurrentWidget(m_audioPage);

    const auto applyThemeColor = [this](const ThemeDefinition& theme) {
        m_visualizer->setColor(QColor(theme.accent));
    };
    applyThemeColor(ThemeManager::instance().currentTheme());
    connect(&ThemeManager::instance(), &ThemeManager::themeChanged, this, applyThemeColor);

    connect(&CoverLoader::instance(), &CoverLoader::loaded, this, [this](const QUrl& url) {
        if (url == m_coverUrl) {
            updateCover();
        }
    });
    updateCover();
}

void NowPlayingView::setTrack(const Track& track)
{
    m_currentTrack = track;
    if (m_lyricsJob != 0 && m_ytdlp) {
        m_ytdlp->cancel(m_lyricsJob);
        m_lyricsJob = 0;
    }
    m_lyricsText->clear();
    m_title->setText(track.title);
    m_artist->setText(track.artist);
    m_album->setText(track.album);
    m_coverUrl = track.coverUrl;
    if (!m_coverUrl.isEmpty()) {
        CoverLoader::instance().request(m_coverUrl);
    }
    updateCover();
}

void NowPlayingView::clearTrack()
{
    m_title->setText(i18n("Nothing playing"));
    m_artist->clear();
    m_album->clear();
    m_source->clear();
    m_coverUrl.clear();
    updateCover();
}

void NowPlayingView::setSourceInfo(const QString& info)
{
    m_source->setText(info);
}

void NowPlayingView::setPlaying(bool playing)
{
    m_visualizer->setActive(playing);
}

void NowPlayingView::setVideoMode(bool video)
{
    m_videoMode = video;
    updateMode();
}

void NowPlayingView::setVideoAvailable(bool available)
{
    m_videoAvailable = available;
    updateMode();
}

void NowPlayingView::updateMode()
{
    const bool showVideo = m_videoMode && m_videoAvailable;
    if (showVideo) {
        ensureVideoWidget();
    }
    // Leaving Video mode hides the surface; MpvVideoWidget::hideEvent then sets vid=no
    // while the audio keeps playing.
    m_stack->setCurrentWidget((showVideo && m_video) ? static_cast<QWidget*>(m_video) : m_audioPage);
    m_note->setText(m_videoMode && !m_videoAvailable
        ? i18n("This source has no video, so it plays audio only.")
        : QString());
}

void NowPlayingView::showDownloadQueued()
{
    m_download->showQueued();
}

void NowPlayingView::ensureVideoWidget()
{
    if (m_video || !m_engine) {
        return;
    }
    m_video = new MpvVideoWidget(m_engine, this);
    connect(m_video, &MpvVideoWidget::renderError, this, [this](const QString& msg) {
        m_note->setText(msg);
        m_stack->setCurrentWidget(m_audioPage);
    });
    m_stack->addWidget(m_video);
}

void NowPlayingView::updateCover()
{
    const QPixmap pm = CoverLoader::instance().pixmap(m_coverUrl);
    if (pm.isNull()) {
        m_cover->setPixmap(QPixmap());
        m_cover->setText(QString(QChar(0x266A)));
        return;
    }
    m_cover->setText(QString());
    m_cover->setPixmap(pm.scaled(m_cover->size(), Qt::KeepAspectRatio, Qt::SmoothTransformation));
}


void NowPlayingView::updateLoopLabel(qint64 aMs, qint64 bMs)
{
    if (aMs < 0 && bMs < 0) {
        m_loopLabel->clear();
        return;
    }
    const QString aText = aMs >= 0 ? ui::formatTime(aMs) : QStringLiteral("--:--");
    const QString bText = bMs >= 0 ? ui::formatTime(bMs) : QStringLiteral("--:--");
    m_loopLabel->setText(i18n("A-B Loop: %1 - %2").arg(aText, bText));
}

void NowPlayingView::applyLyricsFontSize(int pt)
{
    QFont f = m_lyricsText->font();
    f.setPointSize(pt);
    m_lyricsText->setFont(f);
}

void NowPlayingView::fetchLyrics()
{
    if (!m_ytdlp || !m_currentTrack.isValid()) {
        return;
    }
    if (m_lyricsJob != 0) {
        m_ytdlp->cancel(m_lyricsJob);
    }
    m_lyricsFetch->setEnabled(false);
    m_lyricsText->setPlainText(i18n("Loading lyrics and captions..."));
    m_lyricsJob = m_ytdlp->fetchLyricsOrDescription(m_currentTrack, [this](const QString& text, const QString& err) {
        m_lyricsJob = 0;
        m_lyricsFetch->setEnabled(true);
        if (!err.isEmpty() && text.isEmpty()) {
            m_lyricsText->setPlainText(err);
        } else {
            m_lyricsText->setPlainText(text);
        }
    });
}

} // namespace audcalc
