import { describe, expect, it } from "vitest";
import { visitorHeaders } from "./visitor";

const from = (value?: string) => new Headers(value ? { "x-forwarded-for": value } : {});

describe("visitorHeaders", () => {
  it("sends the address added by the platform, not one the sender made up", () => {
    expect(visitorHeaders(from("1.1.1.1, 203.0.113.7"), "shared", 0)).toEqual({
      "X-Client-IP": "203.0.113.7",
      "X-SB-Proxy": "shared",
    });
  });

  it("skips later proxies", () => {
    expect(visitorHeaders(from("1.1.1.1, 203.0.113.7, 10.0.0.1"), "", 1)).toEqual({
      "X-Client-IP": "203.0.113.7",
    });
  });

  it("names no address when there is none", () => {
    expect(visitorHeaders(from(), "", 0)).toEqual({});
  });
});
