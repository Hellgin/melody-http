package com.distantmelody.library.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

class ServiceUtilTest
{
	private HttpServer server;
	private String base;

	@BeforeEach
	void start() throws IOException
	{
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/json", e -> reply(e, 200, "{\"a\":1}"));
		server.createContext("/target", e -> reply(e, 200, "target"));
		server.createContext("/redirect", e -> {
			e.getResponseHeaders().add("Location", base + "/target");
			reply(e, 302, "moved");
		});
		server.createContext("/status/", e -> {
			String path = e.getRequestURI().getPath();
			int status = Integer.parseInt(path.substring(path.lastIndexOf('/') + 1));
			reply(e, status, "body of " + status);
		});
		server.createContext("/json-error", e -> reply(e, 400, "{\"error\":\"bad id\"}"));
		server.createContext("/empty-error", e -> {
			e.sendResponseHeaders(404, -1);
			e.close();
		});
		server.createContext("/big-error", e -> reply(e, 500, "x".repeat(2000)));
		server.createContext("/big", e -> reply(e, 200, "x".repeat(2000)));
		server.createContext("/big-chunked", e -> {
			e.sendResponseHeaders(200, 0);
			try (OutputStream out = e.getResponseBody())
			{
				for (int i = 0; i < 20; i++)
				{
					out.write("x".repeat(100).getBytes(StandardCharsets.UTF_8));
				}
			}
		});
		server.createContext("/slow", e -> {
			try
			{
				Thread.sleep(2000);
			}
			catch (InterruptedException interrupted)
			{
				Thread.currentThread().interrupt();
			}
			reply(e, 200, "late");
		});
		server.start();
		base = "http://127.0.0.1:" + server.getAddress().getPort();
	}

	@AfterEach
	void stop()
	{
		server.stop(0);
	}

	private static void reply(HttpExchange e, int status, String body) throws IOException
	{
		byte[] data = body.getBytes(StandardCharsets.UTF_8);
		e.sendResponseHeaders(status, data.length);
		try (OutputStream out = e.getResponseBody())
		{
			out.write(data);
		}
	}

	@Test
	void aCallAnswersWithTheResponse()
	{
		SUResponseCode code = new SUResponseCode();
		SUError error = new SUError();
		assertEquals(1, ServiceUtil.JService(base + "/json", null, code, error).getInt("a"));
		assertEquals(200, code.getResponseCode());
		assertNull(error.getException());
	}

	@Test
	void aRedirectIsNotFollowedUnlessTheCallAsks()
	{
		SUResponseCode code = new SUResponseCode();
		assertEquals("moved", ServiceUtil.stringService(base + "/redirect", null, new SUMethod("GET"), code));
		assertEquals(302, code.getResponseCode());

		SUResponseCode followed = new SUResponseCode();
		assertEquals("target", ServiceUtil.stringService(base + "/redirect", null, new SUMethod("GET"), new SUFollowRedirects(), followed));
		assertEquals(200, followed.getResponseCode());
	}

	@Test
	void everyStatusAnswersWithItsBody()
	{
		for (int status : new int[] {200, 201, 202, 203, 300, 301, 302, 303, 307, 308, 400, 401, 403, 404, 409, 422, 429, 500, 502, 503})
		{
			SUResponseCode code = new SUResponseCode();
			SUError error = new SUError();
			assertEquals("body of " + status, ServiceUtil.stringService(base + "/status/" + status, null, new SUMethod("GET"), code, error));
			assertEquals(status, code.getResponseCode());
			assertNull(error.getException(), "status " + status);
		}

		SUResponseCode jsonCode = new SUResponseCode();
		SUError jsonError = new SUError();
		assertEquals("bad id", ServiceUtil.JService(base + "/json-error", null, jsonCode, jsonError).getString("error"));
		assertEquals(400, jsonCode.getResponseCode());
		assertNull(jsonError.getException());
	}

	@Test
	void anErrorStatusWithoutABodyAnswersEmpty()
	{
		SUResponseCode code = new SUResponseCode();
		SUError error = new SUError();
		assertEquals("", ServiceUtil.stringService(base + "/empty-error", null, new SUMethod("GET"), code, error));
		assertEquals(404, code.getResponseCode());
		assertNull(error.getException());
	}

	@Test
	void anErrorBodyOverTheLimitFails()
	{
		SUResponseCode code = new SUResponseCode();
		SUError error = new SUError();
		assertEquals("", ServiceUtil.stringService(base + "/big-error", null, new SUMaxResponseSize(1000), code, error));
		assertEquals(500, code.getResponseCode());
		assertInstanceOf(IOException.class, error.getException());
	}

	@Test
	void aResponseOverTheLimitFails()
	{
		SUError declared = new SUError();
		assertEquals("", ServiceUtil.stringService(base + "/big", null, new SUMaxResponseSize(1000), declared));
		assertInstanceOf(IOException.class, declared.getException());

		SUError chunked = new SUError();
		assertEquals("", ServiceUtil.stringService(base + "/big-chunked", null, new SUMaxResponseSize(1000), chunked));
		assertInstanceOf(IOException.class, chunked.getException());

		SUError fits = new SUError();
		assertEquals(2000, ServiceUtil.stringService(base + "/big-chunked", null, new SUMaxResponseSize(2000), fits).length());
		assertNull(fits.getException());
	}

	@Test
	void aSlowServiceTimesOut()
	{
		SUError error = new SUError();
		assertEquals("", ServiceUtil.stringService(base + "/slow", null, new SUTimeout(1000, 200), error));
		assertInstanceOf(SocketTimeoutException.class, error.getException());
	}

	@Test
	void aFailureWithoutAnErrorIsLoggedWithoutTheQuery()
	{
		List<LogRecord> records = new ArrayList<LogRecord>();
		Handler handler = new Handler()
		{
			@Override
			public void publish(LogRecord record)
			{
				records.add(record);
			}

			@Override
			public void flush()
			{
			}

			@Override
			public void close()
			{
			}
		};
		Logger log = Logger.getLogger(ServiceUtil.class.getName());
		log.addHandler(handler);
		try
		{
			assertEquals("", ServiceUtil.stringService(base + "/big-error?key=secret", null, new SUMaxResponseSize(1000)));
		}
		finally
		{
			log.removeHandler(handler);
		}
		assertEquals(1, records.size());
		String line = MessageFormat.format(records.get(0).getMessage(), records.get(0).getParameters());
		assertTrue(line.contains(base + "/big-error"));
		assertTrue(line.contains("HTTP 500"));
		assertFalse(line.contains("secret"));
	}

	@Test
	void aResponseThatIsNotJsonGoesToTheError()
	{
		SUError error = new SUError();
		assertNull(ServiceUtil.JService(base + "/target", null, error));
		assertNotNull(error.getException());
	}
}
