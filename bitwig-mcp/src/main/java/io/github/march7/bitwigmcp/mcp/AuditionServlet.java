package io.github.march7.bitwigmcp.mcp;

import io.github.march7.bitwigmcp.bitwig.BitwigApiFacade;
import io.github.march7.bitwigmcp.bitwig.BitwigApiFacade.PresetTarget;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.features.presets.PresetIndex;
import io.github.march7.bitwigmcp.features.presets.PresetIndex.AuditionFile;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.sql.SQLException;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/** File-based catalog opens this local confirmation page. Never accept a browser-supplied file path. */
final class AuditionServlet extends HttpServlet {
    private final BitwigApiFacade api;
    private final PresetIndex index;
    private record Request(String token, long created, String id, String hash, AuditionFile file, PresetTarget target) {}
    private Request pending;
    private final FavoriteSync favorites;

    AuditionServlet(BitwigApiFacade api, PresetIndex index, ClassLoader loader) {
        favorites = new FavoriteSync(index, loader);
        this.api = api;
        this.index = index;
    }

    private static boolean local(HttpServletRequest req, HttpServletResponse res, boolean write) throws IOException {
        String host = "127.0.0.1:" + req.getLocalPort();
        if (!"127.0.0.1".equals(req.getRemoteAddr()) || !host.equals(req.getHeader("Host"))
                || (write && !("http://" + host).equals(req.getHeader("Origin")))) {
            res.sendError(403);
            return false;
        }
        res.setContentType("text/html;charset=UTF-8");
        res.setHeader("Cache-Control", "no-store");
        res.setHeader("Content-Security-Policy", "default-src 'none'; style-src 'unsafe-inline'; frame-ancestors 'none'; form-action 'self'; base-uri 'none'");
        res.setHeader("Cross-Origin-Opener-Policy", "same-origin");
        return true;
    }

    private static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private static void page(HttpServletResponse res, String title, String body) throws IOException {
        res.getWriter().write("""
            <!doctype html><html lang="ja"><meta charset="UTF-8">
            <meta name="viewport" content="width=device-width,initial-scale=1">
            <title>Bitwig • プリセット読み込み</title>
            <style>
            body{background:#10151d;color:#edf2f6;font:16px/1.65 system-ui;margin:7vh auto;width:min(90%,500px);overflow-wrap:anywhere}
            main{padding:24px;background:#19212c;border:1px solid #394758;border-radius:14px}
            h1{margin:8px 0;font-size:22px}strong{color:#78e3ce}small{color:#a0afbd}b{color:#ffc594}
            button{width:100%;font:inherit;font-weight:600;padding:12px;border:none;border-radius:8px;background:#78e3ce;color:#10151d;cursor:pointer}
            </style><main><strong>Bitwig Studio</strong><h1>""" + title + "</h1>" + body
            + "<p><small>この画面を閉じると試聴一覧に戻れます。</small></p></main></html>");
    }

    private static String summary(Request r) {
        var t = r.target();
        return "<p><small>プロジェクト / トラック</small><br>" + escape(t.project()) + " / "
            + (t.position() + 1) + " · " + escape(t.track()) + "</p><p><small>" + escape(r.file().plugin())
            + "</small><br>" + escape(r.file().path().getFileName().toString()) + "</p>";
    }

    @Override protected synchronized void doGet(HttpServletRequest req, HttpServletResponse res) throws IOException {
        if (!local(req, res, false)) return;
        if (req.getPathInfo() != null) {
            if ("/favorites".equals(req.getPathInfo()) || "/collections".equals(req.getPathInfo())) favorites.handle(req, res);
            else res.sendError(404);
            return;
        }
        String id = req.getParameter("id"), hash = req.getParameter("wav");
        if (id == null || !id.matches("[0-9a-f-]{36}") || hash == null || !hash.matches("[0-9a-f]{64}")) {
            res.sendError(400);
            return;
        }
        try {
            var file = index.auditionFile(id, hash);
            var target = api.selectedPresetTarget(null, null);
            pending = new Request(UUID.randomUUID().toString(), System.nanoTime(), id, hash, file, target);
            String action = target.replace() ? "音源を置き換える" : "音源を挿入する";
            String note = target.replace() ? "現在の「" + escape(target.chain().get(target.index()).name())
                + "」とその設定・内部チェーンを置き換えます。" : "メインチェーンの " + (target.index() + 1) + " 番目に挿入します。";
            page(res, "選択トラックに読み込み", summary(pending) + "<p><b>" + note + "</b></p>"
                + "<form method=post action=/audition><input type=hidden name=token value=\"" + pending.token()
                + "\"><button>" + action + "</button></form><small>確認は60秒間有効です。キャンセルするにはこの画面を閉じてください。</small>");
        } catch (BitwigApiException ex) {
            page(res, "読み込み先を確認できません", escape(ex.getMessage()));
        } catch (IOException | SQLException ex) {
            page(res, "プリセットを確認できません", "索引と試聴一覧を更新してください。");
        }
    }

    @Override protected synchronized void doPost(HttpServletRequest req, HttpServletResponse res) throws IOException {
        if (!local(req, res, true)) return;
        if (req.getPathInfo() != null) {
            if ("/favorites".equals(req.getPathInfo()) || "/collections".equals(req.getPathInfo())) favorites.handle(req, res);
            else res.sendError(404);
            return;
        }
        var r = pending;
        if (r == null || !r.token().equals(req.getParameter("token"))
                || System.nanoTime() - r.created() > TimeUnit.SECONDS.toNanos(60)) {
            res.setStatus(409);
            page(res, "確認が無効になりました", "一覧から選び直してください。");
            return;
        }
        pending = null;
        try {
            if (!r.file().equals(index.auditionFile(r.id(), r.hash()))) throw new IOException();
        } catch (IOException | SQLException ex) {
            page(res, "プリセットが変わりました", "索引と試聴一覧を更新してください。");
            return;
        }
        try {
            api.selectedPresetTarget(r.target(), r.file().path().toString());
            page(res, "読み込みをリクエストしました", summary(r) + "Bitwig で音源の反映を確認してください。");
        } catch (BitwigApiException ex) {
            page(res, "読み込みを確認できません", escape(ex.getMessage()) + "<p>再試行の前に Bitwig の状態を確認してください。</p>");
        }
    }
}
