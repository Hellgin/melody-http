# melody-http

HTTP helper in `com.distantmelody.library.service`. `ServiceUtil` and the `SU*` types (`SUError`, `SUFollowRedirects`, `SUHeader`, `SUMaxResponseSize`, `SUMethod`, `SUOption`, `SUProxy`, `SUResponseCode`, `SUResponseHeaders`, `SUTimeout`) travel together. The only library dependency is `com.distantmelody:melody-json`.

```xml
<dependency>
  <groupId>com.distantmelody</groupId>
  <artifactId>melody-http</artifactId>
  <version>1.0.4</version>
</dependency>
```

Since 1.0.4 a call answers with the body the service sent, whatever the status, and `SUResponseCode` has the status. A status of 400 or more is no longer a failure: nothing goes to `SUError` or the log. Before, it answered with an empty response and the exception for the status.

Since 1.0.3 a call has limits unless it sets its own:

- It waits 10 seconds for a connection and 120 seconds for the next bytes of the response (`ServiceUtil.DEFAULT_CONNECT_TIMEOUT` and `DEFAULT_READ_TIMEOUT`). `SUTimeout` sets other values; `SUTimeout(0)` waits without a limit, as every call did before.
- It reads at most 64 MB (`DEFAULT_MAX_RESPONSE_SIZE`). `SUMaxResponseSize` sets another limit.
- It does not follow redirects: the answer is the redirect itself, with its status in `SUResponseCode`. `SUFollowRedirects` follows them to the same protocol.

A call that fails (no connection, a timeout, a response over its limit) answers with an empty response, as before. Its exception goes to the call's `SUError`; without one it
is logged through `java.util.logging` (the URL without its query, the exception type and the HTTP status), where before
it was dropped.

`melody-json` is a compile dependency, so a project that depends on `melody-http` can import `com.distantmelody.library.json.J` without declaring `melody-json` itself.

```
mvn test
```

Apache License 2.0. See [LICENSE](LICENSE).

Publishing to Maven Central uses `mvn -Prelease deploy`. The `melody-json` version in `pom.xml` has to be on Central first. It needs a Central Portal token in `settings.xml` under server id `central`, and working GPG signing.
