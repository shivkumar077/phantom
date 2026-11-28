package io.phantom.connector.protocol;

/**
 * PHANTOM Connector Protocol (PCP) v1 constants and endpoint paths.
 */
public final class PcpProtocol {

    public static final String VERSION = "pcp/v1";

    public static final String ENROLL_PATH = "/pcp/v1/enroll";
    public static final String HEARTBEAT_PATH = "/pcp/v1/heartbeat";
    public static final String POLL_JOBS_PATH = "/pcp/v1/jobs/poll";
    public static final String ACK_JOB_PATH_TEMPLATE = "/pcp/v1/jobs/%s/ack";
    public static final String JOB_EVENTS_PATH_TEMPLATE = "/pcp/v1/jobs/%s/events";
    public static final String SUBMIT_RESULTS_PATH_TEMPLATE = "/pcp/v1/jobs/%s/results";
    public static final String COMPLETE_JOB_PATH_TEMPLATE = "/pcp/v1/jobs/%s/complete";
    public static final String TELEMETRY_BATCH_PATH = "/pcp/v1/telemetry/batch";
    public static final String INGEST_OBSERVATIONS_PATH = "/pcp/v1/discovery/observations";
    public static final String RENEW_CERTIFICATE_PATH = "/pcp/v1/certificates/renew";

    private PcpProtocol() {
    }
}
