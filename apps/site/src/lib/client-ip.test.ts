import { describe, expect, it } from "vitest";
import { clientIp, visitorHeaders } from "./client-ip";

const from = (value?: string) => new Headers(value ? { "x-forwarded-for": value } : {});

describe("clientIp", () => {
  it("takes the address added by the platform, not one the sender made up", () => {
    expect(clientIp(from("203.0.113.7"), 0)).toBe("203.0.113.7");
    expect(clientIp(from("1.1.1.1, 2.2.2.2, 203.0.113.7"), 0)).toBe("203.0.113.7");
  });

  it("skips our own proxies", () => {
    expect(clientIp(from("9.9.9.9, 203.0.113.7, 10.0.0.1"), 1)).toBe("203.0.113.7");
    expect(clientIp(from("203.0.113.7"), 3)).toBe("203.0.113.7");
  });

  it("is empty when there is no address", () => {
    expect(clientIp(from(), 0)).toBe("");
    expect(clientIp(from(" , "), 0)).toBe("");
  });
});

describe("visitorHeaders", () => {
  it("names the visitor, and proves who is asking only when a shared value is set", () => {
    delete process.env.SB_PROXY_SECRET;
    expect(visitorHeaders(from("1.1.1.1, 203.0.113.7"))).toEqual({ "X-Client-IP": "203.0.113.7" });
    process.env.SB_PROXY_SECRET = "shared";
    expect(visitorHeaders(from("203.0.113.7"))).toEqual({
      "X-Client-IP": "203.0.113.7",
      "X-SB-Proxy": "shared",
    });
    delete process.env.SB_PROXY_SECRET;
  });
});
