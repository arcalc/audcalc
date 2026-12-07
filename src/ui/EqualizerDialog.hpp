#pragma once

#include <QDialog>
#include <QList>

class QComboBox;
class QLabel;
class QSlider;

namespace audcalc {

class MpvEngine;

// 10-band graphic equalizer dialog with built-in presets and live mpv filter updates.
class EqualizerDialog : public QDialog {
    Q_OBJECT

public:
    explicit EqualizerDialog(MpvEngine* engine, QWidget* parent = nullptr);

private:
    void applyPreset(const QString& name);
    void onSliderChanged();
    void updateLabels();
    QList<double> currentGains() const;
    void setSliders(const QList<double>& gains);

    MpvEngine*      m_engine = nullptr;
    QComboBox*      m_preset = nullptr;
    QList<QSlider*> m_sliders;
    QList<QLabel*>  m_valueLabels;
    QString         m_initialPreset;
    QList<double>   m_initialGains;
    bool            m_updating = false;
};

} // namespace audcalc
