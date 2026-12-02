#pragma once

#include <QString>
#include <QToolButton>

class QMenu;

namespace audcalc {

// Split button: clicking the face downloads with the default format, the arrow
// opens a menu with every audio/video format. Shows "Queued" briefly as feedback.
class DownloadButton : public QToolButton {
    Q_OBJECT

public:
    explicit DownloadButton(const char* english, QWidget* parent = nullptr);

    void showQueued();

signals:
    void formatChosen(const QString& formatKey);

private:
    void rebuild();

    const char* m_english;
    QMenu*      m_menu = nullptr;
    bool        m_queued = false;
};

} // namespace audcalc
