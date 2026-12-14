#include "ui/HomeView.hpp"

#include <QDirIterator>
#include <QFrame>
#include <QHBoxLayout>
#include <QLabel>
#include <QListWidget>
#include <QPushButton>
#include <QScrollArea>
#include <QSet>
#include <QVBoxLayout>

#include "core/ConfigManager.hpp"
#include "core/DatabaseManager.hpp"
#include "core/Translator.hpp"
#include "providers/QuranAudioProvider.hpp"
#include "providers/SuggestionsManager.hpp"

namespace audcalc {

namespace {
QFrame* makeStatCard(const QString& title, QLabel** valueLabelOut)
{
    auto* card = new QFrame;
    card->setObjectName(QStringLiteral("homeStatCard"));
    card->setFrameShape(QFrame::StyledPanel);
    auto* lay = new QVBoxLayout(card);
    lay->setContentsMargins(16, 14, 16, 14);
    lay->setSpacing(4);

    auto* val = new QLabel(QStringLiteral("0"));
    val->setStyleSheet(QStringLiteral("font-size: 22px; font-weight: 700;"));
    auto* lbl = new QLabel(title);
    lbl->setStyleSheet(QStringLiteral("font-size: 11px; font-weight: 600; opacity: 0.75;"));

    lay->addWidget(val);
    lay->addWidget(lbl);
    *valueLabelOut = val;
    return card;
}
} // namespace

HomeView::HomeView(SuggestionsManager* suggestions, QuranAudioProvider* quran, QWidget* parent)
    : QWidget(parent)
    , m_suggestions(suggestions)
    , m_quran(quran)
{
    buildUi();
    if (m_suggestions) {
        connect(m_suggestions, &SuggestionsManager::suggestionsUpdated, this, &HomeView::refresh);
    }
    if (m_quran) {
        connect(m_quran, &QuranAudioProvider::recitersUpdated, this, &HomeView::populateStats);
    }
    refresh();
}

void HomeView::buildUi()
{
    auto* outer = new QVBoxLayout(this);
    outer->setContentsMargins(0, 0, 0, 0);

    auto* scroll = new QScrollArea;
    scroll->setWidgetResizable(true);
    scroll->setFrameShape(QFrame::NoFrame);
    outer->addWidget(scroll);

    auto* container = new QWidget;
    auto* root = new QVBoxLayout(container);
    root->setContentsMargins(20, 18, 20, 20);
    root->setSpacing(18);
    scroll->setWidget(container);

    // Header + Shuffle
    auto* headerRow = new QHBoxLayout;
    auto* heading = new QLabel(i18n("Home"));
    heading->setStyleSheet(QStringLiteral("font-size: 20px; font-weight: 700;"));
    m_shuffleBtn = new QPushButton(i18n("Shuffle Suggestions"));
    m_shuffleBtn->setCursor(Qt::PointingHandCursor);
    connect(m_shuffleBtn, &QPushButton::clicked, this, &HomeView::populateLists);
    headerRow->addWidget(heading);
    headerRow->addStretch();
    headerRow->addWidget(m_shuffleBtn);
    root->addLayout(headerRow);

    // 3 Hero Stat Cards: TRACKS, FOLDERS, RECITERS
    auto* statsRow = new QHBoxLayout;
    statsRow->setSpacing(12);
    statsRow->addWidget(makeStatCard(i18n("TRACKS"), &m_tracksCountLabel), 1);
    statsRow->addWidget(makeStatCard(i18n("FOLDERS"), &m_foldersCountLabel), 1);
    auto* recitersCard = makeStatCard(i18n("RECITERS"), &m_recitersCountLabel);
    statsRow->addWidget(recitersCard, 1);
    root->addLayout(statsRow);

    // Quran Suggestions + Lectures Suggestions (2 columns)
    auto* sugRow = new QHBoxLayout;
    sugRow->setSpacing(14);

    auto* quranBox = new QVBoxLayout;
    auto* qHeader = new QHBoxLayout;
    auto* qTitle = new QLabel(i18n("Quran Suggestions"));
    qTitle->setStyleSheet(QStringLiteral("font-size: 14px; font-weight: 700;"));
    auto* qOpenBtn = new QPushButton(QStringLiteral("→"));
    qOpenBtn->setFixedWidth(36);
    connect(qOpenBtn, &QPushButton::clicked, this, &HomeView::navigateToQuran);
    qHeader->addWidget(qTitle);
    qHeader->addStretch();
    qHeader->addWidget(qOpenBtn);
    quranBox->addLayout(qHeader);
    m_quranList = new QListWidget;
    m_quranList->setMinimumHeight(180);
    connect(m_quranList, &QListWidget::itemDoubleClicked, this, [this](QListWidgetItem* item) {
        const int row = m_quranList->row(item);
        if (row >= 0 && row < m_quranTracks.size()) {
            emit playTrackRequested(m_quranTracks.at(row), m_quranTracks, row);
        }
    });
    quranBox->addWidget(m_quranList);
    sugRow->addLayout(quranBox, 1);

    auto* lecBox = new QVBoxLayout;
    auto* lHeader = new QHBoxLayout;
    auto* lTitle = new QLabel(i18n("Lectures Suggestions"));
    lTitle->setStyleSheet(QStringLiteral("font-size: 14px; font-weight: 700;"));
    auto* lOpenBtn = new QPushButton(QStringLiteral("→"));
    lOpenBtn->setFixedWidth(36);
    connect(lOpenBtn, &QPushButton::clicked, this, &HomeView::navigateToSearch);
    lHeader->addWidget(lTitle);
    lHeader->addStretch();
    lHeader->addWidget(lOpenBtn);
    lecBox->addLayout(lHeader);
    m_lecturesList = new QListWidget;
    m_lecturesList->setMinimumHeight(180);
    connect(m_lecturesList, &QListWidget::itemDoubleClicked, this, [this](QListWidgetItem* item) {
        const int row = m_lecturesList->row(item);
        if (row >= 0 && row < m_lecturesTracks.size()) {
            emit playTrackRequested(m_lecturesTracks.at(row), m_lecturesTracks, row);
        }
    });
    lecBox->addWidget(m_lecturesList);
    sugRow->addLayout(lecBox, 1);

    root->addLayout(sugRow);

    // History + Most Played (2 columns)
    auto* bottomRow = new QHBoxLayout;
    bottomRow->setSpacing(14);

    auto* histBox = new QVBoxLayout;
    auto* hHeader = new QHBoxLayout;
    auto* hTitle = new QLabel(i18n("History"));
    hTitle->setStyleSheet(QStringLiteral("font-size: 14px; font-weight: 700;"));
    m_historyMoreBtn = new QPushButton(QStringLiteral("→"));
    m_historyMoreBtn->setFixedWidth(36);
    connect(m_historyMoreBtn, &QPushButton::clicked, this, &HomeView::navigateToHistory);
    hHeader->addWidget(hTitle);
    hHeader->addStretch();
    hHeader->addWidget(m_historyMoreBtn);
    histBox->addLayout(hHeader);
    m_historyList = new QListWidget;
    m_historyList->setMinimumHeight(180);
    connect(m_historyList, &QListWidget::itemDoubleClicked, this, [this](QListWidgetItem* item) {
        const int row = m_historyList->row(item);
        if (row >= 0 && row < m_historyTracks.size()) {
            emit playTrackRequested(m_historyTracks.at(row), m_historyTracks, row);
        }
    });
    histBox->addWidget(m_historyList);
    bottomRow->addLayout(histBox, 1);

    auto* mpBox = new QVBoxLayout;
    auto* mpTitle = new QLabel(i18n("Most Played"));
    mpTitle->setStyleSheet(QStringLiteral("font-size: 14px; font-weight: 700;"));
    mpBox->addWidget(mpTitle);
    m_mostPlayedList = new QListWidget;
    m_mostPlayedList->setMinimumHeight(180);
    connect(m_mostPlayedList, &QListWidget::itemDoubleClicked, this, [this](QListWidgetItem* item) {
        const int row = m_mostPlayedList->row(item);
        if (row >= 0 && row < m_mostPlayedTracks.size()) {
            emit playTrackRequested(m_mostPlayedTracks.at(row), m_mostPlayedTracks, row);
        }
    });
    mpBox->addWidget(m_mostPlayedList);
    bottomRow->addLayout(mpBox, 1);

    root->addLayout(bottomRow);
    root->addStretch();
}

void HomeView::refresh()
{
    populateStats();
    populateLists();
}

void HomeView::populateStats()
{
    const QString rootDir = ConfigManager::instance().downloadDir();
    const QStringList excluded = ConfigManager::instance().excludedFolders();
    int trackCount = 0;
    QSet<QString> folders;

    static const QStringList kExts = {
        QStringLiteral("*.mp3"), QStringLiteral("*.m4a"), QStringLiteral("*.opus"),
        QStringLiteral("*.flac"), QStringLiteral("*.ogg"), QStringLiteral("*.wav")
    };
    QDirIterator it(rootDir, kExts, QDir::Files, QDirIterator::Subdirectories);
    while (it.hasNext()) {
        const QString file = it.next();
        bool skip = false;
        for (const QString& ex : excluded) {
            if (!ex.isEmpty() && file.startsWith(ex)) {
                skip = true;
                break;
            }
        }
        if (skip) continue;
        ++trackCount;
        folders.insert(QFileInfo(file).absolutePath());
    }

    m_tracksCountLabel->setText(QString::number(trackCount));
    m_foldersCountLabel->setText(QString::number(folders.size()));
    m_recitersCountLabel->setText(QString::number(m_quran ? m_quran->reciters().size() : 0));
}

void HomeView::populateLists()
{
    m_quranList->clear();
    m_lecturesList->clear();
    if (m_suggestions) {
        m_quranTracks = m_suggestions->randomizedQuranSuggestions(6);
        for (const Track& t : std::as_const(m_quranTracks)) {
            m_quranList->addItem(QStringLiteral("%1 — %2").arg(t.title, t.artist));
        }

        m_lecturesTracks = m_suggestions->randomizedLecturesSuggestions(6);
        for (const Track& t : std::as_const(m_lecturesTracks)) {
            m_lecturesList->addItem(QStringLiteral("%1 — %2").arg(t.title, t.artist));
        }
    }

    m_historyList->clear();
    m_historyTracks = DatabaseManager::instance().history(12);
    for (const Track& t : std::as_const(m_historyTracks)) {
        m_historyList->addItem(QStringLiteral("%1 — %2").arg(t.title, t.artist));
    }

    m_mostPlayedList->clear();
    m_mostPlayedTracks.clear();
    const auto top = DatabaseManager::instance().mostPlayed(12);
    int rank = 1;
    for (const auto& pair : top) {
        m_mostPlayedTracks.append(pair.first);
        m_mostPlayedList->addItem(QStringLiteral("#%1  %2 — %3 (%4 Times)")
                                      .arg(rank++)
                                      .arg(pair.first.title, pair.first.artist)
                                      .arg(pair.second));
    }
}

} // namespace audcalc
