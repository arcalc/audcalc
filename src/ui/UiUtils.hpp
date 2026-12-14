#pragma once

#include <algorithm>
#include <QAbstractItemView>
#include <QColor>
#include <QHeaderView>
#include <QList>
#include <QString>
#include <QTreeWidget>
#include <QTreeWidgetItem>
#include <QVariant>

#include "core/Track.hpp"

namespace audcalc::ui {

// m:ss, or h:mm:ss for long items.
inline QString formatTime(qint64 ms)
{
    const qint64 total = std::max<qint64>(0, ms) / 1000;
    const qint64 h = total / 3600;
    const qint64 m = (total % 3600) / 60;
    const qint64 s = total % 60;
    if (h > 0) {
        return QStringLiteral("%1:%2:%3").arg(h).arg(m, 2, 10, QLatin1Char('0')).arg(s, 2, 10, QLatin1Char('0'));
    }
    return QStringLiteral("%1:%2").arg(m).arg(s, 2, 10, QLatin1Char('0'));
}

inline QString sourceBadge(Source s)
{
    switch (s) {
    case Source::YouTube:      return QStringLiteral("YT");
    case Source::YouTubeMusic: return QStringLiteral("YM");
    case Source::SoundCloud:   return QStringLiteral("SC");
    case Source::Spotify:      return QStringLiteral("SP");
    case Source::Local:        return QStringLiteral("LC");
    case Source::ArchiveOrg:   return QStringLiteral("IA");
    case Source::MP3Quran:     return QStringLiteral("MQ");
    case Source::QuranicAudio: return QStringLiteral("QA");
    case Source::Islamway:     return QStringLiteral("IW");
    case Source::CustomRepo:   return QStringLiteral("CR");
    }
    return QStringLiteral("??");
}

inline QColor sourceColor(Source s)
{
    switch (s) {
    case Source::YouTube:      return QColor(0xD9, 0x3A, 0x2F);
    case Source::YouTubeMusic: return QColor(0xC2, 0x1F, 0x3A);
    case Source::SoundCloud:   return QColor(0xE8, 0x6A, 0x10);
    case Source::Spotify:      return QColor(0x1E, 0x9E, 0x4F);
    case Source::Local:        return QColor(0x80, 0x80, 0x80);
    case Source::ArchiveOrg:   return QColor(0x4A, 0x76, 0xA8);
    case Source::MP3Quran:     return QColor(0x1E, 0x7A, 0x6D);
    case Source::QuranicAudio: return QColor(0x2B, 0x6C, 0xB0);
    case Source::Islamway:     return QColor(0x6B, 0x46, 0xC1);
    case Source::CustomRepo:   return QColor(0x71, 0x80, 0x96);
    }
    return QColor(0x80, 0x80, 0x80);
}

// Tree with the columns Title / Artist / Album / Source / Time.
inline QTreeWidget* createTrackTree(QWidget* parent)
{
    auto* tree = new QTreeWidget(parent);
    tree->setColumnCount(5);
    tree->setHeaderLabels({QStringLiteral("Title"), QStringLiteral("Artist"), QStringLiteral("Album"),
                           QStringLiteral("Source"), QStringLiteral("Time")});
    tree->setRootIsDecorated(false);
    tree->setAlternatingRowColors(true);
    tree->setUniformRowHeights(true);
    tree->setSelectionMode(QAbstractItemView::ExtendedSelection);
    tree->setContextMenuPolicy(Qt::CustomContextMenu);
    tree->header()->setSectionResizeMode(0, QHeaderView::Stretch);
    tree->header()->setSectionResizeMode(1, QHeaderView::Interactive);
    tree->header()->setSectionResizeMode(2, QHeaderView::Interactive);
    tree->header()->setSectionResizeMode(3, QHeaderView::ResizeToContents);
    tree->header()->setSectionResizeMode(4, QHeaderView::ResizeToContents);
    tree->setColumnWidth(1, 180);
    tree->setColumnWidth(2, 160);
    return tree;
}

inline QTreeWidgetItem* addTrackItem(QTreeWidget* tree, const Track& track)
{
    auto* item = new QTreeWidgetItem(tree);
    item->setText(0, track.title);
    item->setText(1, track.artist);
    item->setText(2, track.album);
    item->setText(3, sourceDisplayName(track.source));
    item->setForeground(3, sourceColor(track.source));
    item->setText(4, track.durationMs > 0 ? formatTime(track.durationMs) : QString());
    item->setTextAlignment(4, Qt::AlignRight | Qt::AlignVCenter);
    item->setData(0, Qt::UserRole, QVariant::fromValue(track));
    return item;
}

inline Track trackOf(const QTreeWidgetItem* item)
{
    return item ? item->data(0, Qt::UserRole).value<Track>() : Track();
}

inline QList<Track> selectedTracks(const QTreeWidget* tree)
{
    QList<Track> out;
    const QList<QTreeWidgetItem*> items = tree->selectedItems();
    for (const QTreeWidgetItem* item : items) {
        const Track t = trackOf(item);
        if (t.isValid()) {
            out.append(t);
        }
    }
    return out;
}

inline QList<Track> allTracks(const QTreeWidget* tree)
{
    QList<Track> out;
    for (int i = 0; i < tree->topLevelItemCount(); ++i) {
        const Track t = trackOf(tree->topLevelItem(i));
        if (t.isValid()) {
            out.append(t);
        }
    }
    return out;
}

} // namespace audcalc::ui
