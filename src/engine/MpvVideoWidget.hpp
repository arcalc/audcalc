#pragma once

#include <QOpenGLWidget>
#include <QPointer>
#include <QString>

#include "engine/MpvEngine.hpp"

struct mpv_render_context;

namespace audcalc {

// Renders libmpv video into an OpenGL widget through mpv_render_context.
class MpvVideoWidget : public QOpenGLWidget {
    Q_OBJECT

public:
    explicit MpvVideoWidget(MpvEngine* engine, QWidget* parent = nullptr);
    ~MpvVideoWidget() override;

signals:
    void renderError(const QString& message);

protected:
    void initializeGL() override;
    void paintGL() override;
    void resizeGL(int width, int height) override;
    void showEvent(QShowEvent* event) override;
    void hideEvent(QHideEvent* event) override;

private slots:
    void releaseRenderContext();

private:
    static void* getProcAddress(void* ctx, const char* name);
    static void onMpvUpdate(void* ctx);

    QPointer<MpvEngine> m_engine;
    mpv_render_context* m_render = nullptr;
};

} // namespace audcalc
