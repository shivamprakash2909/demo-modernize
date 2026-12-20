package com.lumenpoc.eflow.web.config;

/**
 * Runtime configuration resolved from environment variables.
 * Secrets (passwords, crypto key) have no default values per Section 10.7.
 */
public class EflowProperties {
    public String temporalAddress() { return env("TEMPORAL_ADDRESS", "temporal:7233"); }
    public String temporalNamespace() { return env("TEMPORAL_NAMESPACE", "default"); }
    public String addressTaskQueue() { return env("TASK_QUEUE_ADDRESS", "address"); }
    public String notificationTaskQueue() { return env("TASK_QUEUE_NOTIFICATION", "notification"); }

    public String dbUrl() { return env("EFLOW_DB_URL", "jdbc:postgresql://postgres:5432/eflow"); }
    public String dbUser() { return env("EFLOW_DB_USER", "eflow_user"); }
    public String dbPassword() { return requireEnv("EFLOW_DB_PASSWORD"); }

    public String brokerUrl() { return env("ARTEMIS_URL", "tcp://artemis:61616"); }
    public String brokerUser() { return env("ARTEMIS_USER", "artemis"); }
    public String brokerPassword() { return requireEnv("ARTEMIS_PASSWORD"); }

    public String webOrderQueue() { return env("QUEUE_WEB_ORDER", "jms.WebOrderQueue"); }
    public String orderQueue() { return env("QUEUE_ORDER", "jms.OrderQueue"); }
    public String notificationQueue() { return env("QUEUE_NOTIFICATION", "jms.NotificationQueue"); }

    public String addressSoapEndpoint() { return env("SOAP_ADDRESS_ENDPOINT", "http://downstream-sim:8090/oms/services"); }
    public int soapTimeoutMs() { return Integer.parseInt(env("SOAP_TIMEOUT_MS", "500")); }
    public String soapUser() { return env("SOAP_SERVICE_USER", "oms_ws_user"); }
    public String soapPassword() { return env("SOAP_SERVICE_PASSWORD", ""); }

    public String cryptoKeyBase64() { return requireEnv("EFLOW_CRYPTO_KEY"); }

    private static String env(String key, String def) {
        String v = System.getenv(key);
        if (v == null || v.trim().isEmpty()) {
            v = System.getProperty(key);
        }
        return (v == null || v.trim().isEmpty()) ? def : v.trim();
    }

    private static String requireEnv(String key) {
        String v = env(key, null);
        if (v == null) {
            throw new IllegalStateException("Required environment variable missing: " + key);
        }
        return v;
    }
}
