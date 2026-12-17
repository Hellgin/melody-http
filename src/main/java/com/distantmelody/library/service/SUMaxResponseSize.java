package com.distantmelody.library.service;

/** The largest response, in bytes, the call reads. A bigger one fails as a connection error does. */
public class SUMaxResponseSize extends SUOption{
	
	long bytes;
	
	public SUMaxResponseSize(long bytes)
	{
		this.bytes = bytes;
	}
}
