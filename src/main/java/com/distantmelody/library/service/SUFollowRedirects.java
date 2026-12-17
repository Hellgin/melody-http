package com.distantmelody.library.service;

/**
 * Follows a redirect (3xx) to the same protocol. Without it the call answers with the redirect itself, so a request
 * does not go to a host the caller did not name.
 */
public class SUFollowRedirects extends SUOption{
}
