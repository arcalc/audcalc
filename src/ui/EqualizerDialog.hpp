#pragma once

#include <QDialog>
#include <QList>

class QComboBox;
class QLabel;
class QSlider;

namespace audcalc {

class MpvEngine;

// 10-band graphic equalizer + preamp dialog with built-in presets and live mpv filter updates.
class EqualizerDialog : public QDialog {
    Q_OBJECT

public:
    explicit EqualizerDialog(MpvEngine* engine, QWidget* parent = nullptr);

private:
    void applyPreset(const QString& name);
    void onSliderChanged();
    void updateLabels();
    QList<double> currentGains() const;
    double currentPreamp() const;
    void setSliders(const QList<double>& gains, double preamp);

    MpvEngine*      m_engine = nullptr;
    QComboBox*      m_preset = nullptr;
    QSlider*        m_preampSlider = nullptr;
    QLabel*         m_preampValue = nullptr;
    QList<QSlider*> m_sliders;
    QSlider*        m_bassSlider = nullptr;
    QSlider*        m_trebleSlider = nullptr;
    QSlider*        m_volBoostSlider = nullptr;
    QComboBox*      m_natureCombo = nullptr;
    QList<QLabel*>  m_valueLabels;
    QString         m_initialPreset;
    QList<double>   m_initialGains;
    double          m_initialPreamp = 0.0;
    bool            m_updating = false;
};

} // namespace audcalc
