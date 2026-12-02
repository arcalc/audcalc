#include "ui/PlayerBar.hpp"

#include <algorithm>

#include <QFontMetrics>
#include <QHBoxLayout>
#include <QLabel>
#include <QMouseEvent>
#include <QPushButton>
#include <QSignalBlocker>
#include <QSlider>
#include <QStyle>
#include <QStyleOptionSlider>
#include <QToolButton>
#include <QVBoxLayout>

#include <limits>

#include "core/Translator.hpp"
#include "ui/CoverLoader.hpp"
#include "ui/DownloadButton.hpp"
#include "ui/UiUtils.hpp"

namespace audcalc {

namespace {

constexpr int kCoverSize = 56;
constexpr int kTextWidth = 300;

// A slider that jumps to the clicked position (and still allows dragging the handle).
class SeekSlider : public QSlider {
public:
    explicit SeekSlider(Qt::Orientation orientation, QWidget* parent = nullptr)
        : QSlider(orientation, parent)
    {
    }

protected:
    void mousePressEvent(QMouseEvent* event) override
    {
        if (event->button() == Qt::LeftButton && maximum() > minimum()) {
            QStyleOptionSlider opt;
            initStyleOption(&opt);
            const QRect handle = style()->subControlRect(QStyle::CC_Slider, &opt, QStyle::SC_SliderHandle, this);
            if (!handle.contains(event->position().toPoint())) {
                const int value = QStyle::sliderValueFromPosition(minimum(), maximum(),
                                                                  static_cast<int>(event->position().x()), width());
                setSliderDown(true);   // emits sliderPressed
                setValue(value);       // emits valueChanged
                setSliderDown(false);  // emits sliderReleased
                event->accept();
                return;
            }
        }
        QSlider::mousePressEvent(event);
    }
};

int clampToInt(qint64 v)
{
    return static_cast<int>(std::clamp<qint64>(v, 0, std::numeric_limits<int>::max()));
}

} // namespace

PlayerBar::PlayerBar(QWidget* parent)
    : QWidget(parent)
{
    setObjectName(QStringLiteral("playerBar"));
    setMinimumHeight(88);

    auto* root = new QHBoxLayout(this);
    root->setContentsMargins(14, 8, 14, 8);
    root->setSpacing(16);

    // Left: cover and text.
    m_cover = new QLabel(this);
    m_cover->setObjectName(QStringLiteral("cover"));
    m_cover->setFixedSize(kCoverSize, kCoverSize);
    m_cover->setAlignment(Qt::AlignCenter);
    root->addWidget(m_cover);

    auto* text = new QVBoxLayout;
    text->setSpacing(1);
    m_title = new QLabel(QStringLiteral("Nothing playing"), this);
    m_title->setObjectName(QStringLiteral("trackTitle"));
    m_title->setFixedWidth(kTextWidth);
    m_subtitle = new QLabel(this);
    m_subtitle->setObjectName(QStringLiteral("trackSubtitle"));
    m_subtitle->setFixedWidth(kTextWidth);
    m_info = new QLabel(this);
    m_info->setObjectName(QStringLiteral("sourceInfo"));
    m_info->setFixedWidth(kTextWidth);
    text->addStretch(1);
    text->addWidget(m_title);
    text->addWidget(m_subtitle);
    text->addWidget(m_info);
    text->addStretch(1);
    root->addLayout(text);

    // Center: transport and seek.
    auto* center = new QVBoxLayout;
    center->setSpacing(4);

    auto* transport = new QHBoxLayout;
    transport->addStretch(1);
    m_prev = new QToolButton(this);
    m_prev->setToolTip(QStringLiteral("Previous"));
    m_prev->setIcon(style()->standardIcon(QStyle::SP_MediaSkipBackward));
    m_play = new QToolButton(this);
    m_play->setObjectName(QStringLiteral("playButton"));
    m_next = new QToolButton(this);
    m_next->setToolTip(QStringLiteral("Next"));
    m_next->setIcon(style()->standardIcon(QStyle::SP_MediaSkipForward));
    for (QToolButton* b : {m_prev, m_play, m_next}) {
        b->setAutoRaise(true);
        b->setIconSize(QSize(26, 26));
        b->setCursor(Qt::PointingHandCursor);
    }
    transport->addWidget(m_prev);
    transport->addWidget(m_play);
    transport->addWidget(m_next);
    m_download = new DownloadButton("Download Current", this);
    transport->addSpacing(14);
    transport->addWidget(m_download);
    transport->addStretch(1);
    center->addLayout(transport);

    auto* seekRow = new QHBoxLayout;
    m_elapsed = new QLabel(QStringLiteral("0:00"), this);
    m_elapsed->setMinimumWidth(44);
    m_elapsed->setAlignment(Qt::AlignRight | Qt::AlignVCenter);
    m_seek = new SeekSlider(Qt::Horizontal, this);
    m_seek->setRange(0, 0);
    m_seek->setEnabled(false);
    m_seek->setLayoutDirection(Qt::LeftToRight);   // the timeline always runs left to right
    m_total = new QLabel(QStringLiteral("0:00"), this);
    m_total->setMinimumWidth(44);
    seekRow->addWidget(m_elapsed);
    seekRow->addWidget(m_seek, 1);
    seekRow->addWidget(m_total);
    m_elapsed->setLayoutDirection(Qt::LeftToRight);
    m_total->setLayoutDirection(Qt::LeftToRight);
    center->addLayout(seekRow);
    root->addLayout(center, 1);

    // Right: mode and volume.
    m_modeButton = new QPushButton(QStringLiteral("Audio only"), this);
    m_modeButton->setObjectName(QStringLiteral("modeButton"));
    m_modeButton->setCheckable(true);
    m_modeButton->setMinimumWidth(110);
    m_modeButton->setAccessibleName(QStringLiteral("Playback mode"));
    m_modeButton->setAccessibleDescription(
        QStringLiteral("Switches between audio-only playback and video playback. Shortcut: Control Shift V."));
    root->addWidget(m_modeButton);

    auto* volumeLabel = new QLabel(QStringLiteral("Vol"), this);
    m_volume = new SeekSlider(Qt::Horizontal, this);
    m_volume->setRange(0, 100);
    m_volume->setFixedWidth(110);
    root->addWidget(volumeLabel);
    root->addWidget(m_volume);

    updatePlayIcon();

    connect(m_download, &DownloadButton::formatChosen, this, &PlayerBar::downloadRequested);
    connect(&Translator::instance(), &Translator::languageChanged, this, [this]() {
        updatePlayIcon();
        updateModeButton();
        if (m_coverUrl.isEmpty() && m_subtitle->text().isEmpty()) {
            m_title->setText(i18n("Nothing playing"));
        }
    });
    connect(m_prev, &QToolButton::clicked, this, &PlayerBar::previousClicked);
    connect(m_next, &QToolButton::clicked, this, &PlayerBar::nextClicked);
    connect(m_play, &QToolButton::clicked, this, &PlayerBar::playPauseClicked);
    connect(m_modeButton, &QPushButton::toggled, this, [this](bool video) {
        m_videoMode = video;
        updateModeButton();
        emit videoModeToggled(video);
    });
    updateModeButton();

    connect(m_seek, &QSlider::sliderPressed, this, [this]() { m_seeking = true; });
    connect(m_seek, &QSlider::valueChanged, this, [this](int value) {
        if (m_seeking) {
            m_elapsed->setText(ui::formatTime(value));
        }
    });
    connect(m_seek, &QSlider::sliderReleased, this, [this]() {
        m_seeking = false;
        emit seekRequested(m_seek->value());
    });
    connect(m_volume, &QSlider::valueChanged, this, [this](int value) {
        if (!m_updatingVolume) {
            emit volumeChanged(value);
        }
    });

    connect(&CoverLoader::instance(), &CoverLoader::loaded, this, [this](const QUrl& url) {
        if (url == m_coverUrl) {
            updateCover();
        }
    });
}

void PlayerBar::mousePressEvent(QMouseEvent* event)
{
    if (event->button() == Qt::LeftButton && event->position().x() < kCoverSize + kTextWidth + 40) {
        emit nowPlayingRequested();
    }
    QWidget::mousePressEvent(event);
}

void PlayerBar::setTrack(const Track& track)
{
    const QFontMetrics fmTitle(m_title->font());
    const QFontMetrics fmSub(m_subtitle->font());
    m_title->setText(fmTitle.elidedText(track.title, Qt::ElideRight, kTextWidth));
    m_title->setToolTip(track.title);

    QString sub = track.artist;
    if (!track.album.isEmpty()) {
        sub += (sub.isEmpty() ? QString() : QStringLiteral(" - ")) + track.album;
    }
    m_subtitle->setText(fmSub.elidedText(sub, Qt::ElideRight, kTextWidth));

    m_coverUrl = track.coverUrl;
    if (!m_coverUrl.isEmpty()) {
        CoverLoader::instance().request(m_coverUrl);
    }
    updateCover();
    setPosition(0);
    setDuration(track.durationMs);
}

void PlayerBar::clearTrack()
{
    m_title->setText(i18n("Nothing playing"));
    m_title->setToolTip(QString());
    m_subtitle->clear();
    m_info->clear();
    m_coverUrl.clear();
    updateCover();
    setPosition(0);
    setDuration(0);
}

void PlayerBar::setSourceInfo(const QString& info)
{
    const QFontMetrics fm(m_info->font());
    m_info->setText(fm.elidedText(info, Qt::ElideRight, kTextWidth));
    m_info->setToolTip(info);
}

void PlayerBar::updateCover()
{
    const QPixmap pm = CoverLoader::instance().pixmap(m_coverUrl);
    if (pm.isNull()) {
        m_cover->setPixmap(QPixmap());
        m_cover->setText(QString(QChar(0x266A)));   // musical note placeholder
        return;
    }
    m_cover->setText(QString());
    m_cover->setPixmap(pm.scaled(kCoverSize, kCoverSize, Qt::KeepAspectRatio, Qt::SmoothTransformation));
}

void PlayerBar::setPosition(qint64 ms)
{
    if (m_seeking) {
        return;
    }
    const QSignalBlocker blocker(m_seek);
    m_seek->setValue(clampToInt(ms));
    m_elapsed->setText(ui::formatTime(ms));
}

void PlayerBar::setDuration(qint64 ms)
{
    const QSignalBlocker blocker(m_seek);
    m_seek->setRange(0, ms > 0 ? clampToInt(ms) : 0);
    m_seek->setEnabled(ms > 0);
    m_total->setText(ms > 0 ? ui::formatTime(ms) : QStringLiteral("--:--"));
}

void PlayerBar::setPaused(bool paused)
{
    m_paused = paused;
    updatePlayIcon();
}

void PlayerBar::setLoading(bool loading)
{
    m_loading = loading;
    updatePlayIcon();
}

void PlayerBar::updatePlayIcon()
{
    m_play->setIcon(style()->standardIcon(m_paused ? QStyle::SP_MediaPlay : QStyle::SP_MediaPause));
    m_play->setToolTip(m_loading ? i18n("Loading...") : (m_paused ? i18n("Play") : i18n("Pause")));
}

void PlayerBar::setVideoMode(bool video)
{
    m_videoMode = video;
    updateModeButton();
}

void PlayerBar::updateModeButton()
{
    const QSignalBlocker blocker(m_modeButton);
    m_modeButton->setChecked(m_videoMode);
    m_modeButton->setText(m_videoMode ? i18n("Video") : i18n("Audio only"));
    QString tip = m_videoMode
        ? i18n("Video mode. Click to go back to audio-only (Ctrl+Shift+V).")
        : i18n("Audio-only mode: no video is downloaded or decoded. Click to show video (Ctrl+Shift+V).");
    if (m_videoMode && !m_videoAvailable) {
        tip += QLatin1Char('\n') + i18n("The current source has no video, so it plays audio only.");
    }
    m_modeButton->setToolTip(tip);
}

void PlayerBar::setVideoAvailable(bool available)
{
    m_videoAvailable = available;
    updateModeButton();
}

void PlayerBar::showDownloadQueued()
{
    m_download->showQueued();
}

void PlayerBar::setVolume(int percent)
{
    m_updatingVolume = true;
    m_volume->setValue(std::clamp(percent, 0, 100));
    m_updatingVolume = false;
}

} // namespace audcalc
