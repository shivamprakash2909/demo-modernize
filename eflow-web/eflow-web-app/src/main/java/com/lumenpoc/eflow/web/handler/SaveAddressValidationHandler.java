package com.lumenpoc.eflow.web.handler;

import com.lumenpoc.eflow.web.dao.AddressValidationDao;
import com.lumenpoc.eflow.web.dao.OrderDao;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.transaction.annotation.Transactional;

/**
 * Handler for WF-01 step 2 (saveValidation). Idempotent write of validation result and order history.
 */
public class SaveAddressValidationHandler implements StepHandler {
    private final AddressValidationDao addressValidationDao;
    private final OrderDao orderDao;

    public SaveAddressValidationHandler(AddressValidationDao addressValidationDao, OrderDao orderDao) {
        this.addressValidationDao = addressValidationDao;
        this.orderDao = orderDao;
    }

    @Override
    @Transactional
    public Map<String, Object> execute(Map<String, Object> inputs) {
        String orderId = str(inputs.get("orderId"));
        String workflowId = str(inputs.get("workflowId"));
        String status = str(inputs.get("status"));
        String normalized = str(inputs.get("normalized"));

        addressValidationDao.upsert(orderId, workflowId, status, normalized);
        if (orderDao.exists(orderId)) {
            String orderStatus = "VALID".equals(status) ? "ADDRESS_VALID" : "INVALID_ADDRESS";
            orderDao.updateStatus(orderId, orderStatus, "WF-01", "INVALID".equals(status));
        }

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("orderId", orderId);
        out.put("saved", status);
        out.put("outcome", "VALID".equals(status) ? "VALID" : "INVALID_ADDRESS");
        out.put("replyXml", "<addressValidationReply><status>" + status + "</status></addressValidationReply>");
        return out;
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }
}
