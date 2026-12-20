package com.lumenpoc.eflow.web.controller;

import com.lumenpoc.eflow.web.dao.AddressValidationDao;
import com.lumenpoc.eflow.web.dao.NotificationLogDao;
import com.lumenpoc.eflow.web.dao.OrderDao;
import com.lumenpoc.eflow.web.jms.OrderIntakeListener;
import com.lumenpoc.eflow.web.model.AddressDto;
import com.lumenpoc.eflow.web.model.LineItemDto;
import com.lumenpoc.eflow.web.model.OrderDocument;
import com.lumenpoc.eflow.web.temporal.SimpleWorkflowClient;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseBody;

/**
 * Spring MVC UI & JSON controller for the Simple-tier /eflow pages (Section 7).
 */
@Controller
@RequestMapping("/eflow")
public class OrderUiController {
    private static final List<String> ALLOWED_SERVICES = Arrays.asList("FIBER_INTERNET", "ETHERNET_WAN", "VOIP_TRUNK");

    private final OrderDao orderDao;
    private final AddressValidationDao addressValidationDao;
    private final NotificationLogDao notificationLogDao;
    private final OrderIntakeListener intakeListener;
    private final SimpleWorkflowClient workflowClient;

    public OrderUiController(
            OrderDao orderDao,
            AddressValidationDao addressValidationDao,
            NotificationLogDao notificationLogDao,
            OrderIntakeListener intakeListener,
            SimpleWorkflowClient workflowClient) {
        this.orderDao = orderDao;
        this.addressValidationDao = addressValidationDao;
        this.notificationLogDao = notificationLogDao;
        this.intakeListener = intakeListener;
        this.workflowClient = workflowClient;
    }

    @GetMapping("")
    public String homeRedirect() {
        return "redirect:/eflow/orders/new";
    }

    @GetMapping(value = "/health", produces = MediaType.APPLICATION_JSON_VALUE)
    @ResponseBody
    public Map<String, Object> health() {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("status", "UP");
        m.put("service", "eflow-web");
        return m;
    }

    @GetMapping(value = "/orders/new", produces = MediaType.TEXT_HTML_VALUE)
    @ResponseBody
    public ResponseEntity<String> newOrderForm(HttpServletRequest req) throws IOException {
        String err = req.getParameter("error");
        String html = loadTemplate("/ui/orders-new.html");
        String errorBanner = (err != null && !err.trim().isEmpty())
                ? "<div class=\"alert alert-error\">" + escapeHtml(err) + "</div>"
                : "";
        html = html.replace("{{ERROR_BANNER}}", errorBanner);
        return ResponseEntity.ok().contentType(MediaType.TEXT_HTML).body(html);
    }

    @PostMapping("/orders")
    public String submitOrder(HttpServletRequest req) {
        String orderNumber = trim(req.getParameter("orderNumber"));
        String customerAccount = trim(req.getParameter("customerAccount"));
        String serviceType = trim(req.getParameter("serviceType"));
        String amountStr = trim(req.getParameter("orderAmount"));
        String street = trim(req.getParameter("street"));
        String city = trim(req.getParameter("city"));
        String postcode = trim(req.getParameter("postcode"));
        String scenario = trim(req.getParameter("scenarioSwitch"));
        if (scenario.isEmpty()) { scenario = "HAPPY"; }

        String validationError = validateForm(orderNumber, customerAccount, serviceType, amountStr, street, city, postcode, req);
        if (validationError != null) {
            return "redirect:/eflow/orders/new?error=" + urlEncode(validationError);
        }

        if (orderDao.exists(orderNumber) || workflowClient.isWorkflowRunning("WF-01-" + orderNumber)) {
            return "redirect:/eflow/orders/new?error=" + urlEncode("Order number already exists or workflow is running: " + orderNumber);
        }

        String[] skus = req.getParameterValues("sku");
        String[] qtys = req.getParameterValues("quantity");
        List<LineItemDto> items = new ArrayList<LineItemDto>();
        for (int i = 0; i < skus.length; i++) {
            items.add(new LineItemDto(skus[i].trim(), Integer.parseInt(qtys[i].trim())));
        }

        OrderDocument doc = new OrderDocument();
        doc.setOrderId(orderNumber);
        doc.setCustomerId(customerAccount);
        doc.setAmount(new BigDecimal(amountStr));
        doc.setShipTo(new AddressDto(street, city, postcode));
        doc.setItems(items);

        intakeListener.processOrder(doc, serviceType, scenario, "WEB_UI");
        return "redirect:/eflow/orders/status/" + urlEncode(orderNumber);
    }

    @GetMapping(value = "/orders/status/{id}", produces = MediaType.TEXT_HTML_VALUE)
    @ResponseBody
    public ResponseEntity<String> orderStatusPage(@PathVariable("id") String id) throws IOException {
        String html = loadTemplate("/ui/order-status.html");
        html = html.replace("{{ORDER_ID}}", escapeHtml(id));
        return ResponseEntity.ok().contentType(MediaType.TEXT_HTML).body(html);
    }

    @GetMapping(value = "/api/orders/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
    @ResponseBody
    public ResponseEntity<Map<String, Object>> orderStatusJson(@PathVariable("id") String id) {
        Map<String, Object> order = orderDao.findOrder(id);
        if (order == null) {
            Map<String, Object> err = new LinkedHashMap<String, Object>();
            err.put("error", "Order not found: " + id);
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(err);
        }
        Map<String, Object> resp = new LinkedHashMap<String, Object>();
        resp.put("order", order);
        resp.put("history", orderDao.findHistory(id));
        resp.put("addressValidation", addressValidationDao.findByOrder(id));
        resp.put("notifications", notificationLogDao.findByBusinessId(id));
        resp.put("liveWorkflowWf01", workflowClient.queryStatus("WF-01-" + id));
        resp.put("liveWorkflowWf02", workflowClient.queryStatus("WF-02-" + id));
        return ResponseEntity.ok(resp);
    }

    private String validateForm(
            String orderNumber, String customerAccount, String serviceType,
            String amountStr, String street, String city, String postcode,
            HttpServletRequest req) {
        if (orderNumber.isEmpty() || orderNumber.length() > 20) {
            return "Order number is required and must be at most 20 characters.";
        }
        if (customerAccount.isEmpty() || customerAccount.length() > 20) {
            return "Customer account is required and must be at most 20 characters.";
        }
        if (!ALLOWED_SERVICES.contains(serviceType)) {
            return "Service type is invalid.";
        }
        try {
            BigDecimal amt = new BigDecimal(amountStr);
            if (amt.compareTo(BigDecimal.ZERO) <= 0) {
                return "Order amount must be positive.";
            }
        } catch (Exception e) {
            return "Order amount must be a valid positive decimal.";
        }
        if (street.isEmpty() || city.isEmpty() || postcode.isEmpty()) {
            return "All service address fields (street, city, postcode) are required.";
        }
        String[] skus = req.getParameterValues("sku");
        String[] qtys = req.getParameterValues("quantity");
        if (skus == null || qtys == null || skus.length == 0 || skus.length != qtys.length) {
            return "At least one line item with SKU and quantity is required.";
        }
        for (int i = 0; i < skus.length; i++) {
            if (skus[i] == null || skus[i].trim().isEmpty()) {
                return "Line item SKU cannot be blank.";
            }
            try {
                int q = Integer.parseInt(qtys[i].trim());
                if (q <= 0) { return "Line item quantity must be a positive whole number."; }
            } catch (NumberFormatException e) {
                return "Line item quantity must be a positive whole number.";
            }
        }
        return null;
    }

    private static String trim(String s) { return s == null ? "" : s.trim(); }

    private static String loadTemplate(String path) throws IOException {
        try (InputStream is = OrderUiController.class.getResourceAsStream(path)) {
            if (is == null) {
                throw new IOException("Missing UI template: " + path);
            }
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = is.read(buf)) > 0) {
                bos.write(buf, 0, n);
            }
            return new String(bos.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static String escapeHtml(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }

    private static String urlEncode(String s) {
        try {
            return java.net.URLEncoder.encode(s, "UTF-8");
        } catch (Exception e) {
            return s;
        }
    }
}
