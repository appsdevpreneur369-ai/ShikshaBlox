import { describe, expect, it } from "vitest";
import { clientIp } from "./client-ip";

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
