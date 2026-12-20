package com.lumenpoc.eflow.web.config;

import com.lumenpoc.eflow.web.controller.ActivityRestController;
import com.lumenpoc.eflow.web.controller.OrderUiController;
import com.lumenpoc.eflow.web.dao.AddressValidationDao;
import com.lumenpoc.eflow.web.dao.NotificationLogDao;
import com.lumenpoc.eflow.web.dao.OrderDao;
import com.lumenpoc.eflow.web.handler.PublishOrderNotificationHandler;
import com.lumenpoc.eflow.web.handler.RecordOrderReceivedHandler;
import com.lumenpoc.eflow.web.handler.SaveAddressValidationHandler;
import com.lumenpoc.eflow.web.handler.ValidateAddressHandler;
import com.lumenpoc.eflow.web.jms.ArtemisJmsPublisher;
import com.lumenpoc.eflow.web.jms.ArtemisPublisher;
import com.lumenpoc.eflow.web.jms.NotificationAuditListener;
import com.lumenpoc.eflow.web.jms.OrderIntakeListener;
import com.lumenpoc.eflow.web.security.AesGcmCredentialUtil;
import com.lumenpoc.eflow.web.soap.AddressValidationSoapClient;
import com.lumenpoc.eflow.web.temporal.SimpleWorkflowClient;
import com.lumenpoc.eflow.web.temporal.TemporalSimpleWorkflowClient;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import javax.jms.ConnectionFactory;
import javax.sql.DataSource;
import org.apache.activemq.artemis.jms.client.ActiveMQConnectionFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jms.annotation.EnableJms;
import org.springframework.jms.config.DefaultJmsListenerContainerFactory;
import org.springframework.jms.connection.CachingConnectionFactory;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Spring configuration replacing legacy WebLogic JNDI lookups and XML wiring.
 */
@Configuration
@EnableWebMvc
@EnableJms
@EnableTransactionManagement(proxyTargetClass = true)
public class AppConfig implements WebMvcConfigurer {

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/eflow/static/**")
                .addResourceLocations("classpath:/ui/static/");
    }

    @Bean
    public EflowProperties eflowProperties() {
        return new EflowProperties();
    }

    @Bean
    public AesGcmCredentialUtil aesGcmCredentialUtil(EflowProperties props) {
        return new AesGcmCredentialUtil(props.cryptoKeyBase64());
    }

    @Bean(destroyMethod = "close")
    public DataSource dataSource(EflowProperties props) {
        HikariConfig hc = new HikariConfig();
        hc.setDriverClassName("org.postgresql.Driver");
        hc.setJdbcUrl(props.dbUrl());
        hc.setUsername(props.dbUser());
        hc.setPassword(props.dbPassword());
        hc.setMaximumPoolSize(10);
        return new HikariDataSource(hc);
    }

    @Bean
    public JdbcTemplate jdbcTemplate(DataSource ds) {
        return new JdbcTemplate(ds);
    }

    @Bean
    public PlatformTransactionManager transactionManager(DataSource ds) {
        return new DataSourceTransactionManager(ds);
    }

    @Bean
    public OrderDao orderDao(JdbcTemplate jdbc) {
        return new OrderDao(jdbc);
    }

    @Bean
    public AddressValidationDao addressValidationDao(JdbcTemplate jdbc) {
        return new AddressValidationDao(jdbc);
    }

    @Bean
    public NotificationLogDao notificationLogDao(JdbcTemplate jdbc) {
        return new NotificationLogDao(jdbc);
    }

    @Bean
    public ConnectionFactory jmsConnectionFactory(EflowProperties props) throws Exception {
        ActiveMQConnectionFactory raw = new ActiveMQConnectionFactory(
                props.brokerUrl(), props.brokerUser(), props.brokerPassword());
        CachingConnectionFactory caching = new CachingConnectionFactory(raw);
        caching.setSessionCacheSize(10);
        return caching;
    }

    @Bean
    public DefaultJmsListenerContainerFactory jmsListenerContainerFactory(ConnectionFactory cf) {
        DefaultJmsListenerContainerFactory factory = new DefaultJmsListenerContainerFactory();
        factory.setConnectionFactory(cf);
        factory.setSessionTransacted(true);
        factory.setConcurrency("1-4");
        return factory;
    }

    @Bean
    public ArtemisPublisher artemisPublisher(ConnectionFactory cf) {
        return new ArtemisJmsPublisher(cf);
    }

    @Bean
    public AddressValidationSoapClient addressValidationSoapClient(EflowProperties props) {
        return new AddressValidationSoapClient(
                props.addressSoapEndpoint(), props.soapTimeoutMs(), props.soapUser(), props.soapPassword());
    }

    @Bean
    public ValidateAddressHandler validateAddressHandler(AddressValidationSoapClient client) {
        return new ValidateAddressHandler(client);
    }

    @Bean
    public SaveAddressValidationHandler saveAddressValidationHandler(AddressValidationDao avDao, OrderDao orderDao) {
        return new SaveAddressValidationHandler(avDao, orderDao);
    }

    @Bean
    public PublishOrderNotificationHandler publishOrderNotificationHandler(
            NotificationLogDao logDao, OrderDao orderDao, ArtemisPublisher publisher, EflowProperties props) {
        return new PublishOrderNotificationHandler(logDao, orderDao, publisher, props.notificationQueue());
    }

    @Bean
    public RecordOrderReceivedHandler recordOrderReceivedHandler(OrderDao orderDao) {
        return new RecordOrderReceivedHandler(orderDao);
    }

    @Bean(destroyMethod = "close")
    public TemporalSimpleWorkflowClient simpleWorkflowClient(EflowProperties props) {
        return new TemporalSimpleWorkflowClient(
                props.temporalAddress(), props.temporalNamespace(),
                props.addressTaskQueue(), props.notificationTaskQueue());
    }

    @Bean
    public OrderIntakeListener orderIntakeListener(
            RecordOrderReceivedHandler recHandler, SimpleWorkflowClient wfClient, OrderDao orderDao) {
        return new OrderIntakeListener(recHandler, wfClient, orderDao);
    }

    @Bean
    public NotificationAuditListener notificationAuditListener(NotificationLogDao logDao) {
        return new NotificationAuditListener(logDao);
    }

    @Bean
    public ActivityRestController activityRestController(
            ValidateAddressHandler valHandler,
            SaveAddressValidationHandler saveHandler,
            PublishOrderNotificationHandler notifHandler) {
        return new ActivityRestController(valHandler, saveHandler, notifHandler);
    }

    @Bean
    public OrderUiController orderUiController(
            OrderDao orderDao,
            AddressValidationDao avDao,
            NotificationLogDao notifDao,
            OrderIntakeListener intakeListener,
            SimpleWorkflowClient wfClient) {
        return new OrderUiController(orderDao, avDao, notifDao, intakeListener, wfClient);
    }
}
