#include "ui/PlaylistDownloadDialog.hpp"

#include <QCheckBox>
#include <QComboBox>
#include <QHBoxLayout>
#include <QLabel>
#include <QLineEdit>
#include <QPushButton>
#include <QTreeWidget>
#include <QVBoxLayout>

#include "core/ConfigManager.hpp"
#include "core/DownloadFormats.hpp"
#include "core/DownloadManager.hpp"
#include "core/Translator.hpp"
#include "ui/UiUtils.hpp"

namespace audcalc {

PlaylistDownloadDialog::PlaylistDownloadDialog(const QString& title, const QList<Track>& tracks, QWidget* parent)
    : QDialog(parent)
{
    setWindowTitle(QStringLiteral("Download Playlist"));
    resize(640, 520);

    auto* root = new QVBoxLayout(this);

    auto* heading = new QLabel(title, this);
    heading->setObjectName(QStringLiteral("pageTitle"));
    heading->setWordWrap(true);
    root->addWidget(heading);

    auto* formatRow = new QHBoxLayout;
    formatRow->addWidget(new QLabel(QStringLiteral("Format:"), this));
    m_format = new QComboBox(this);
    const QString current = ConfigManager::instance().downloadFormat();
    for (const DownloadFormat& f : downloadFormats()) {
        m_format->addItem(f.label, f.key);
        if (f.key == current) {
            m_format->setCurrentIndex(m_format->count() - 1);
        }
    }
    formatRow->addWidget(m_format, 1);
    root->addLayout(formatRow);

    m_useFolder = new QCheckBox(QStringLiteral("Create a subfolder named after the playlist"), this);
    m_useFolder->setChecked(true);
    root->addWidget(m_useFolder);

    auto* folderRow = new QHBoxLayout;
    folderRow->addWidget(new QLabel(QStringLiteral("Folder name:"), this));
    m_folder = new QLineEdit(DownloadManager::sanitizeFolderName(title), this);
    m_folder->setLayoutDirection(Qt::LeftToRight);
    folderRow->addWidget(m_folder, 1);
    root->addLayout(folderRow);

    root->addWidget(new QLabel(QStringLiteral("Tracks to download:"), this));
    m_tree = ui::createTrackTree(this);
    for (const Track& t : tracks) {
        QTreeWidgetItem* item = ui::addTrackItem(m_tree, t);
        item->setFlags(item->flags() | Qt::ItemIsUserCheckable);
        item->setCheckState(0, Qt::Checked);
    }
    m_tree->setSelectionMode(QAbstractItemView::NoSelection);
    root->addWidget(m_tree, 1);

    auto* selectRow = new QHBoxLayout;
    auto* all = new QPushButton(QStringLiteral("Select all"), this);
    auto* none = new QPushButton(QStringLiteral("Select none"), this);
    selectRow->addWidget(all);
    selectRow->addWidget(none);
    selectRow->addStretch(1);
    root->addLayout(selectRow);

    auto* buttons = new QHBoxLayout;
    buttons->addStretch(1);
    m_download = new QPushButton(this);
    m_download->setObjectName(QStringLiteral("primaryButton"));
    auto* cancel = new QPushButton(QStringLiteral("Cancel"), this);
    buttons->addWidget(m_download);
    buttons->addWidget(cancel);
    root->addLayout(buttons);

    const auto setAll = [this](Qt::CheckState state) {
        for (int i = 0; i < m_tree->topLevelItemCount(); ++i) {
            m_tree->topLevelItem(i)->setCheckState(0, state);
        }
    };
    connect(all, &QPushButton::clicked, this, [setAll]() { setAll(Qt::Checked); });
    connect(none, &QPushButton::clicked, this, [setAll]() { setAll(Qt::Unchecked); });
    connect(m_tree, &QTreeWidget::itemChanged, this, [this](QTreeWidgetItem*, int) { updateButton(); });
    connect(m_useFolder, &QCheckBox::toggled, m_folder, &QWidget::setEnabled);
    connect(m_download, &QPushButton::clicked, this, &QDialog::accept);
    connect(cancel, &QPushButton::clicked, this, &QDialog::reject);
    connect(&Translator::instance(), &Translator::languageChanged, this, [this]() { updateButton(); });

    Translator::instance().retranslate(this);
    updateButton();
}

void PlaylistDownloadDialog::updateButton()
{
    const int n = static_cast<int>(selectedTracks().size());
    m_download->setText(i18n("Download %1 track(s)").arg(n));
    m_download->setEnabled(n > 0);
}

QList<Track> PlaylistDownloadDialog::selectedTracks() const
{
    QList<Track> out;
    for (int i = 0; i < m_tree->topLevelItemCount(); ++i) {
        const QTreeWidgetItem* item = m_tree->topLevelItem(i);
        if (item->checkState(0) == Qt::Checked) {
            const Track t = ui::trackOf(item);
            if (t.isValid()) {
                out.append(t);
            }
        }
    }
    return out;
}

QString PlaylistDownloadDialog::formatKey() const { return m_format->currentData().toString(); }
bool PlaylistDownloadDialog::useSubfolder() const { return m_useFolder->isChecked(); }
QString PlaylistDownloadDialog::subfolderName() const
{
    return m_useFolder->isChecked() ? m_folder->text().trimmed() : QString();
}

} // namespace audcalc
