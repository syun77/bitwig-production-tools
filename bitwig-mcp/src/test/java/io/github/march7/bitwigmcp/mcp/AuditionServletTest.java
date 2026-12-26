package io.github.march7.bitwigmcp.mcp;

import io.github.march7.bitwigmcp.bitwig.BitwigApiFacade;
import io.github.march7.bitwigmcp.features.presets.PresetIndex;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;
import java.io.*;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;

class AuditionServletTest {
    @Test void onlyExplicitLocalSingleUseConfirmationCanLoad() throws Exception {
        var index = mock(PresetIndex.class);
        var api = mock(BitwigApiFacade.class);
        var target = new BitwigApiFacade.PresetTarget("Test", "abc", 0, "<track>", "Instrument", List.of(), 0, false);
        var req = mock(HttpServletRequest.class);
        var res = mock(HttpServletResponse.class);
        var html = new StringWriter();
        when(res.getWriter()).thenReturn(new PrintWriter(html));
        when(req.getRemoteAddr()).thenReturn("127.0.0.1");
        when(req.getLocalPort()).thenReturn(61169);
        when(req.getHeader("Host")).thenReturn("127.0.0.1:61169");
        var id = UUID.randomUUID().toString();
        var hash = "a".repeat(64);
        when(req.getParameter("id")).thenReturn(id);
        when(req.getParameter("wav")).thenReturn(hash);
        var file = new PresetIndex.AuditionFile("Hive", Path.of("/Hive/Pad.bwpreset"), "1");
        when(index.auditionFile(id,hash)).thenReturn(file);
        when(api.selectedPresetTarget(null,null)).thenReturn(target);
        var servlet = new AuditionServlet(api,index,getClass().getClassLoader());
        servlet.doGet(req,res);
        assertTrue(html.toString().contains("&lt;track&gt;"));
        String token = html.toString().split("name=token value=\"")[1].substring(0,36);
        when(req.getParameter("token")).thenReturn(token);
        servlet.doPost(req,res);
        verify(res).sendError(403);
        verify(api,never()).selectedPresetTarget(eq(target),anyString());
        when(req.getHeader("Origin")).thenReturn("http://127.0.0.1:61169");
        servlet.doPost(req,res);
        servlet.doPost(req,res);
        verify(res).setStatus(409);
        verify(api,times(1)).selectedPresetTarget(target,file.path().toString());
    }
}
