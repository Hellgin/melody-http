# melody-http

HTTP helper in `com.distantmelody.library.service`. `ServiceUtil` and the `SU*` types (`SUError`, `SUHeader`, `SUMethod`, `SUOption`, `SUProxy`, `SUResponseCode`, `SUResponseHeaders`, `SUTimeout`) travel together. The only library dependency is `com.distantmelody:melody-json`.

```xml
<dependency>
  <groupId>com.distantmelody</groupId>
  <artifactId>melody-http</artifactId>
  <version>1.0.2</version>
</dependency>
```

`melody-json` is a compile dependency, so a project that depends on `melody-http` can import `com.distantmelody.library.json.J` without declaring `melody-json` itself.

```
mvn test
```

Apache License 2.0. See [LICENSE](LICENSE).

Publishing to Maven Central uses `mvn -Prelease deploy`. The `melody-json` version in `pom.xml` has to be on Central first. It needs a Central Portal token in `settings.xml` under server id `central`, and working GPG signing.
