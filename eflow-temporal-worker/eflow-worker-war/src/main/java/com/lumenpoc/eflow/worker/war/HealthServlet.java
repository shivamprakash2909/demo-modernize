package com.lumenpoc.eflow.worker.war;

import com.lumenpoc.eflow.worker.bootstrap.WorkerBootstrap;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

@WebServlet(urlPatterns = "/health")
public class HealthServlet extends HttpServlet {
    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        Object attr = getServletContext().getAttribute(WorkerServletListener.ATTR);
        boolean up = (attr instanceof WorkerBootstrap) && ((WorkerBootstrap) attr).isRunning();
        resp.setContentType("application/json");
        resp.setStatus(up ? HttpServletResponse.SC_OK : HttpServletResponse.SC_SERVICE_UNAVAILABLE);
        String json = "{\"status\":\"" + (up ? "UP" : "STARTING") + "\",\"service\":\"eflow-worker\"}";
        resp.getOutputStream().write(json.getBytes(StandardCharsets.UTF_8));
    }
}
