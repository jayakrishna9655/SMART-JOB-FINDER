package com.smartjobfinder.integration.http;

import java.io.IOException;

/** The only way the app downloads job data. Implementations must refuse LinkedIn addresses. */
public interface JobBoardHttpClient {

    record Response(int status, String body) {
    }

    Response get(String url) throws IOException;
}
