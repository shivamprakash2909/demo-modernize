package com.lumenpoc.eflow.worker.war;

import com.lumenpoc.eflow.worker.bootstrap.WorkerBootstrap;
import javax.servlet.ServletContextEvent;
import javax.servlet.ServletContextListener;
import javax.servlet.annotation.WebListener;

@WebListener
public class WorkerServletListener implements ServletContextListener {
    static final String ATTR = "workerBootstrap";

    @Override
    public void contextInitialized(ServletContextEvent sce) {
        WorkerBootstrap bootstrap = new WorkerBootstrap();
        sce.getServletContext().setAttribute(ATTR, bootstrap);
        bootstrap.startAsync();
    }

    @Override
    public void contextDestroyed(ServletContextEvent sce) {
        Object attr = sce.getServletContext().getAttribute(ATTR);
        if (attr instanceof WorkerBootstrap) {
            ((WorkerBootstrap) attr).stop();
        }
    }
}
