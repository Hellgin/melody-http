package com.distantmelody.library.service;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.MalformedURLException;
import java.net.Proxy;
import java.nio.charset.StandardCharsets;
import java.net.URL;
import java.text.ParseException;
import java.util.ArrayList;
import java.util.logging.Level;
import java.util.logging.Logger;

import com.distantmelody.library.json.J;


/**
 * Calls an HTTP service. The call answers with the body the service sent, whatever the status; SUResponseCode has the
 * status. A call that fails (no connection, a timeout, a response bigger than its limit) answers with an empty
 * response; its exception goes to the call's SUError, or to the log when it has none.
 */
public class ServiceUtil 
{
	private static final Logger LOG = Logger.getLogger(ServiceUtil.class.getName());

	/** How long a call waits for a connection, in milliseconds, unless it passes an SUTimeout. */
	public static final int DEFAULT_CONNECT_TIMEOUT = 10000;
	/** How long a call waits for the next bytes of the response, in milliseconds, unless it passes an SUTimeout. */
	public static final int DEFAULT_READ_TIMEOUT = 120000;
	/** The largest response, in bytes, a call reads unless it passes an SUMaxResponseSize. */
	public static final long DEFAULT_MAX_RESPONSE_SIZE = 64L * 1024 * 1024;
	
	public static InputStream streamService(String url,byte[] postData,SUOption... options)
	{
		String proxyAddress = null;
		int proxyPort = 0;
		SUResponseHeaders responseHeaders = null;
		SUResponseCode SUResponseCode = null;
		SUTimeout SUTimeout = null;
		ArrayList<SUHeader> headers = new ArrayList<SUHeader>();
		String method = "POST";
		boolean followRedirects = false;
		long maxResponseSize = DEFAULT_MAX_RESPONSE_SIZE;
		
		for (SUOption o:options)
		{
			if (o instanceof SUProxy)
			{
				SUProxy s = (SUProxy) o;
				proxyAddress = s.proxyAddress;
				proxyPort = s.proxyPort;
			}
			else if (o instanceof SUResponseHeaders)
			{
				responseHeaders = (SUResponseHeaders) o;
			}
			else if (o instanceof SUResponseCode)
			{
				SUResponseCode = (SUResponseCode) o;
			}
			else if (o instanceof SUHeader)
			{
				headers.add((SUHeader) o);
			}
			else if (o instanceof SUMethod)
			{
				method = ((SUMethod)o).method;
			}
			else if (o instanceof SUTimeout)
			{
			    SUTimeout = (SUTimeout)o;
			}
			else if (o instanceof SUFollowRedirects)
			{
				followRedirects = true;
			}
			else if (o instanceof SUMaxResponseSize)
			{
				maxResponseSize = ((SUMaxResponseSize)o).bytes;
			}
		}

		int responseCode = -1;
		try
		{
			URL obj = new URL(url);
			
			HttpURLConnection con = null;
			if (proxyAddress != null)
			{
				Proxy proxy = new Proxy(Proxy.Type.HTTP, new InetSocketAddress(proxyAddress, proxyPort));
				con = (HttpURLConnection) obj.openConnection(proxy);
			}
			else
			{
				con = (HttpURLConnection) obj.openConnection();
			}
			if (SUTimeout != null)
			{
			    con.setConnectTimeout(SUTimeout.connectionTimeout);
			    con.setReadTimeout(SUTimeout.readTimeout);
			}
			else
			{
			    con.setConnectTimeout(DEFAULT_CONNECT_TIMEOUT);
			    con.setReadTimeout(DEFAULT_READ_TIMEOUT);
			}
			con.setInstanceFollowRedirects(followRedirects);

		
			for(SUHeader h:headers)
			{
				con.setRequestProperty(h.key,h.value);
			}
	 
			con.setRequestMethod(method);
	 
	 
			con.setDoOutput(true);
			if (postData != null && postData.length > 0)
			{
				DataOutputStream wr = new DataOutputStream(con.getOutputStream());
				wr.write(postData);
				wr.flush();
				wr.close();
			}
			
			if (responseHeaders != null)
			{
				responseHeaders.headers = con.getHeaderFields();
			}
	 
			responseCode = con.getResponseCode();
			if (SUResponseCode != null)
			{
				SUResponseCode.responseCode = responseCode;
			}
			//HttpURLConnection keeps the body of a status of 400 or more in the error stream; getInputStream throws for it
			InputStream in = responseCode >= 400 ? con.getErrorStream() : con.getInputStream();
			if (in == null)
			{
				return new ByteArrayInputStream(new byte[0]);
			}
			if (con.getContentLengthLong() > maxResponseSize)
			{
				in.close();
				throw new IOException("the response of " + con.getContentLengthLong() + " bytes is larger than " + maxResponseSize + " bytes");
			}
			return new LimitedInputStream(in, maxResponseSize);
		}
		catch(Exception e)
		{    
			failed(options, url, responseCode, e, true);
			return new ByteArrayInputStream(new byte[0]);
		}

	}

	/**
	 * Hands the exception of a failed call to its SUError, or logs it when the call has none. The log line names the
	 * URL without its query, which can hold a key, and not the exception's message, which can repeat the whole URL.
	 */
	private static void failed(SUOption[] options, String url, int responseCode, Exception e, boolean replace)
	{
		for (SUOption o:options)
		{
			if (o instanceof SUError)
			{
				SUError error = (SUError)o;
				if (replace || error.exception == null)
				{
					error.exception = e;
				}
				return;
			}
		}
		LOG.log(Level.WARNING, "Call to {0} failed: {1}{2}", new Object[] {withoutQuery(url), e.getClass().getSimpleName(),
			responseCode < 0 ? "" : " (HTTP " + responseCode + ")"});
	}

	private static String withoutQuery(String url)
	{
		try
		{
			URL u = new URL(url);
			return u.getProtocol() + "://" + u.getHost() + (u.getPort() < 0 ? "" : ":" + u.getPort()) + u.getPath();
		}
		catch (MalformedURLException e)
		{
			return "a malformed URL";
		}
	}

	/** Fails a read that goes past the response size limit. */
	private static class LimitedInputStream extends FilterInputStream
	{
		private final long limit;
		private long count;

		LimitedInputStream(InputStream in, long limit)
		{
			super(in);
			this.limit = limit;
		}

		@Override
		public int read() throws IOException
		{
			int b = super.read();
			if (b >= 0)
			{
				counted(1);
			}
			return b;
		}

		@Override
		public int read(byte[] b, int off, int len) throws IOException
		{
			int n = super.read(b, off, len);
			if (n > 0)
			{
				counted(n);
			}
			return n;
		}

		@Override
		public long skip(long n) throws IOException
		{
			long skipped = super.skip(n);
			counted(skipped);
			return skipped;
		}

		private void counted(long n) throws IOException
		{
			count += n;
			if (count > limit)
			{
				throw new IOException("the response is larger than " + limit + " bytes");
			}
		}
	}
	
	public static byte[] dataService(String url,byte[] postData,SUOption... options)
	{
		ByteArrayOutputStream buffer = new ByteArrayOutputStream();

		int nRead;
		byte[] data = new byte[8192];

		try (InputStream is = streamService(url,postData,options))
		{
			while ((nRead = is.read(data, 0, data.length)) != -1) {
				  buffer.write(data, 0, nRead);
			}
		}
		catch(IOException e)
		{
			failed(options, url, -1, e, false);
			return new byte[0];
		}

		return buffer.toByteArray();	
	}
	
	//so this method can be called from PHP via the skylin bridge. In future improve the skylin bridge so this workarond isnt needed.
	public static String stringService(String url,String postData)
	{
		return stringService(url,postData,new SUOption[0]);
	}
	
	public static String stringService(String url,String postData,SUOption... options)
	{
		if (postData == null)
		{
			return new String(dataService(url,new byte[0],options), StandardCharsets.UTF_8);	
		}
		else
		{
			return new String(dataService(url,postData.getBytes(StandardCharsets.UTF_8),options), StandardCharsets.UTF_8);	
		}
	}
	
	public static J JService(String url,Object j,SUOption... options)
	{
	    String ret;
	    if (j == null)
	    {
		ret = stringService(url,null,options);
	    }
	    else
	    {
		ret = stringService(url,j+"",options);
	    }
	    try
	    {
		return J.fromString(ret);
	    }
	    catch (Exception e)
	    {
		//an empty response without an SUError is a failed call, which is logged already, or a service that answered nothing
		if (!ret.isEmpty() || hasError(options))
		{
		    failed(options, url, -1, new ParseException("Unable to parse Json response:"+ret,0), false);
		}
		return null;
	    }
	}

	private static boolean hasError(SUOption[] options)
	{
		for (SUOption o:options)
		{
			if (o instanceof SUError)
			{
				return true;
			}
		}
		return false;
	}
}
