package com.lumenpoc.eflow.web.handler;

import com.lumenpoc.eflow.web.model.OrderDocument;
import com.lumenpoc.eflow.web.model.OrderXmlCodec;
import com.lumenpoc.eflow.web.soap.AddressValidationSoapClient;
import java.util.LinkedHashMap;
import java.util.Map;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Handler for WF-01 step 1 (validateAddress). Calls address SOAP service and returns valid, invalid, or fault.
 */
public class ValidateAddressHandler implements StepHandler {
    private static final Logger LOG = LogManager.getLogger(ValidateAddressHandler.class);
    private final AddressValidationSoapClient soapClient;

    public ValidateAddressHandler(AddressValidationSoapClient soapClient) {
        this.soapClient = soapClient;
    }

    @Override
    public Map<String, Object> execute(Map<String, Object> inputs) {
        String orderId = str(inputs.get("orderId"));
        String scenario = str(inputs.get("scenario"));
        String street = str(inputs.get("street"));
        String city = str(inputs.get("city"));
        String postcode = str(inputs.get("postcode"));

        String orderXml = str(inputs.get("orderXml"));
        if ((street.isEmpty() || city.isEmpty() || postcode.isEmpty()) && !orderXml.isEmpty()) {
            OrderDocument doc = OrderXmlCodec.orderFromXml(orderXml);
            if (doc.getShipTo() != null) {
                street = doc.getShipTo().getStreet();
                city = doc.getShipTo().getCity();
                postcode = doc.getShipTo().getPostcode();
            }
            if (orderId.isEmpty()) {
                orderId = doc.getOrderId();
            }
        }

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("orderId", orderId);
        try {
            AddressValidationSoapClient.ValidationResponse resp = soapClient.validateAddress(scenario, street, city, postcode);
            String status = "VALID".equalsIgnoreCase(resp.getStatus()) ? "VALID" : "INVALID";
            out.put("status", status);
            out.put("normalized", resp.getNormalized());
            out.put("available", Boolean.TRUE);
        } catch (Exception e) {
            LOG.warn("Address SOAP validation unavailable for order {}: {}", orderId, e.getMessage());
            out.put("status", "UNAVAILABLE");
            out.put("normalized", "");
            out.put("available", Boolean.FALSE);
            out.put("error", e.getMessage());
        }
        return out;
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }
}
