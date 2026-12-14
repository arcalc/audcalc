#include "ui/QuranAudioView.hpp"

#include <QComboBox>
#include <QHBoxLayout>
#include <QLabel>
#include <QLineEdit>
#include <QListWidget>
#include <QPushButton>
#include <QSplitter>
#include <QVBoxLayout>

#include "core/ConfigManager.hpp"
#include "core/Translator.hpp"

namespace audcalc {

QuranAudioView::QuranAudioView(QuranAudioProvider* provider, QWidget* parent)
    : QWidget(parent)
    , m_provider(provider)
{
    buildUi();
    if (m_provider) {
        connect(m_provider, &QuranAudioProvider::recitersUpdated, this, &QuranAudioView::refreshReciterList);
        m_provider->fetchReciters();
    }
    refreshReciterList();
}

void QuranAudioView::buildUi()
{
    auto* root = new QVBoxLayout(this);
    root->setContentsMargins(16, 14, 16, 14);
    root->setSpacing(10);

    auto* title = new QLabel(i18n("Holy Quran (Audio-Only)"));
    title->setStyleSheet(QStringLiteral("font-size: 18px; font-weight: 700;"));
    root->addWidget(title);

    auto* filterRow = new QHBoxLayout;
    m_searchEdit = new QLineEdit;
    m_searchEdit->setPlaceholderText(i18n("Search any Sheikh / Reciter (e.g. Husary, Minshawi, Afasy)..."));
    m_riwayaCombo = new QComboBox;
    m_riwayaCombo->addItems({
        QStringLiteral("All"),
        QStringLiteral("Hafs"),
        QStringLiteral("Warsh"),
        QStringLiteral("Qalun"),
        QStringLiteral("Shu'bah"),
        QStringLiteral("Al-Duri"),
    });
    filterRow->addWidget(m_searchEdit, 1);
    filterRow->addWidget(m_riwayaCombo);
    root->addLayout(filterRow);

    connect(m_searchEdit, &QLineEdit::textChanged, this, &QuranAudioView::refreshReciterList);
    connect(m_riwayaCombo, &QComboBox::currentTextChanged, this, &QuranAudioView::refreshReciterList);

    auto* splitter = new QSplitter(Qt::Horizontal);

    // Left: Reciters list
    m_recitersList = new QListWidget;
    m_recitersList->setMinimumWidth(260);
    connect(m_recitersList, &QListWidget::currentRowChanged, this, &QuranAudioView::selectReciter);
    splitter->addWidget(m_recitersList);

    // Right: Selected reciter + 114 Surahs
    auto* rightPane = new QWidget;
    auto* rightLay = new QVBoxLayout(rightPane);
    rightLay->setContentsMargins(8, 0, 0, 0);
    rightLay->setSpacing(8);

    auto* actionRow = new QHBoxLayout;
    m_selectedLabel = new QLabel(i18n("Select a Reciter"));
    m_selectedLabel->setStyleSheet(QStringLiteral("font-size: 14px; font-weight: 700;"));
    m_playAllBtn = new QPushButton(i18n("Play All (114 Surahs)"));
    m_downloadAllBtn = new QPushButton(i18n("Download Full Mushaf"));
    actionRow->addWidget(m_selectedLabel, 1);
    actionRow->addWidget(m_playAllBtn);
    actionRow->addWidget(m_downloadAllBtn);
    rightLay->addLayout(actionRow);

    m_surahsList = new QListWidget;
    connect(m_surahsList, &QListWidget::itemDoubleClicked, this, [this](QListWidgetItem* item) {
        const int row = m_surahsList->row(item);
        if (row >= 0 && row < m_currentSurahs.size()) {
            emit playFromContextRequested(m_currentSurahs.at(row), m_currentSurahs, row);
        }
    });
    rightLay->addWidget(m_surahsList, 1);

    auto* singleRow = new QHBoxLayout;
    auto* playOneBtn = new QPushButton(i18n("Play Selected Surah"));
    auto* dlOneBtn = new QPushButton(i18n("Download Selected Surah"));
    connect(playOneBtn, &QPushButton::clicked, this, [this]() {
        const int row = m_surahsList->currentRow();
        if (row >= 0 && row < m_currentSurahs.size()) {
            emit playFromContextRequested(m_currentSurahs.at(row), m_currentSurahs, row);
        }
    });
    connect(dlOneBtn, &QPushButton::clicked, this, [this]() {
        const int row = m_surahsList->currentRow();
        if (row >= 0 && row < m_currentSurahs.size()) {
            emit downloadRequested(m_currentSurahs.at(row), ConfigManager::instance().downloadFormat());
        }
    });
    singleRow->addWidget(playOneBtn);
    singleRow->addWidget(dlOneBtn);
    singleRow->addStretch();
    rightLay->addLayout(singleRow);

    connect(m_playAllBtn, &QPushButton::clicked, this, [this]() {
        if (!m_currentSurahs.isEmpty()) {
            emit playFromContextRequested(m_currentSurahs.first(), m_currentSurahs, 0);
        }
    });
    connect(m_downloadAllBtn, &QPushButton::clicked, this, [this]() {
        if (!m_currentSurahs.isEmpty()) {
            emit downloadPlaylistRequested(m_selectedReciter.nameEn + QStringLiteral(" (") + m_selectedReciter.riwaya + QStringLiteral(")"),
                                           m_currentSurahs);
        }
    });

    splitter->addWidget(rightPane);
    splitter->setStretchFactor(0, 1);
    splitter->setStretchFactor(1, 2);
    root->addWidget(splitter, 1);
}

void QuranAudioView::refreshReciterList()
{
    m_recitersList->clear();
    if (!m_provider) return;
    m_visibleReciters = m_provider->searchReciters(m_searchEdit->text(), m_riwayaCombo->currentText());
    for (const QuranReciter& r : std::as_const(m_visibleReciters)) {
        m_recitersList->addItem(QStringLiteral("%1  [%2]").arg(r.nameEn, r.riwaya));
    }
    if (!m_visibleReciters.isEmpty()) {
        m_recitersList->setCurrentRow(0);
    }
}

void QuranAudioView::selectReciter(int row)
{
    m_surahsList->clear();
    m_currentSurahs.clear();
    if (row < 0 || row >= m_visibleReciters.size()) return;
    m_selectedReciter = m_visibleReciters.at(row);
    m_selectedLabel->setText(QStringLiteral("%1 — %2").arg(m_selectedReciter.nameEn, m_selectedReciter.riwaya));
    m_currentSurahs = QuranAudioProvider::surahTracksForReciter(m_selectedReciter);
    for (const Track& t : std::as_const(m_currentSurahs)) {
        m_surahsList->addItem(t.title);
    }
}

} // namespace audcalc
