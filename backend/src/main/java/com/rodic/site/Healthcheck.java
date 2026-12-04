package com.rodic.site;

/** Standalone container probe; does not initialize Spring or connect to the database. */
public final class Healthcheck {
  public static void main(String[] args) throws Exception {
    var connection =
        (java.net.HttpURLConnection)
            new java.net.URI("http://127.0.0.1:8080/health").toURL().openConnection();
    connection.setConnectTimeout(2000);
    connection.setReadTimeout(2000);
    try {
      if (connection.getResponseCode() != 200) System.exit(1);
    } finally {
      connection.disconnect();
    }
  }
}
