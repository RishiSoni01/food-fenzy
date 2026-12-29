package com.foodfenzy.auth;

import jakarta.servlet.http.HttpServletRequest;
import java.net.InetAddress;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Only a configured edge peer may supply the single, overwritten client address. */
@Component
public class ClientAddress {
  private final List<String> proxies;

  public ClientAddress(@Value("${app.trusted-proxies:}") String proxies) {
    this.proxies =
        Arrays.stream(proxies.split(",")).map(String::strip).filter(x -> !x.isEmpty()).toList();
  }

  public String resolve(HttpServletRequest request) {
    String peer = request.getRemoteAddr();
    boolean trusted =
        proxies.stream()
            .anyMatch(
                host -> {
                  try {
                    return Arrays.stream(InetAddress.getAllByName(host))
                        .anyMatch(ip -> ip.getHostAddress().equals(peer));
                  } catch (Exception ignored) {
                    return false;
                  }
                });
    String client = request.getHeader("X-Real-IP");
    if (trusted && client != null && client.length() <= 45 && client.matches("[0-9a-fA-F:.]+")) {
      try {
        return InetAddress.getByName(client).getHostAddress();
      } catch (Exception ignored) {
        /* Fail closed to peer attribution. */
      }
    }
    return peer;
  }
}
