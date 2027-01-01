import { assertEquals } from "https://deno.land/std@0.224.0/assert/mod.ts";
import { createPlaceOrderHandler } from "./index.ts";

function makeRequest(requestId: string) {
  return new Request("http://localhost/place-order", {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      "x-forwarded-for": "198.51.100.1",
    },
    body: JSON.stringify({
      request_id: requestId,
      turnstile_token: "tok",
      branch_slug: "hay-al-wafaa",
      customer_name: "أحمد علي",
      customer_phone: "07801234567",
      fulfillment: "pickup",
      delivery_area_id: null,
      address_note: "",
      items: [{ variant_id: "00000000-0000-0000-0000-000000000004", qty: 1 }],
      expected_total_iqd: 65000,
    }),
  });
}

function createMockDb(opts: { failTelegram?: boolean } = {}) {
  let notifiedAt: string | null = null;
  let claimedAt: number | null = null;
  const orderId = "00000000-0000-0000-0000-000000000099";

  return {
    get notifiedAt() {
      return notifiedAt;
    },
    client: {
      async rpc(fn: string, _params?: Record<string, unknown>) {
        if (fn === "place_order") {
          return {
            data: {
              order_id: orderId,
              request_id: "00000000-0000-0000-0000-000000000010",
              order_code: "JA-1001",
              tracking_token: "00000000-0000-0000-0000-000000000020",
              status: "pending",
              subtotal_iqd: 65000,
              delivery_fee_iqd: 0,
              total_iqd: 65000,
              branch_whatsapp: "9647800000000",
              already_notified: notifiedAt !== null,
              notification_text: notifiedAt === null ? "طلب جديد #JA-1001" : null,
            },
            error: null,
          };
        }
        if (fn === "claim_order_notification") {
          const now = Date.now();
          if (notifiedAt !== null) return { data: false, error: null };
          if (claimedAt !== null && now - claimedAt < 30_000) {
            return { data: false, error: null };
          }
          claimedAt = now;
          return { data: true, error: null };
        }
        if (fn === "release_order_notification_claim") {
          claimedAt = null;
          return { data: null, error: null };
        }
        return { data: null, error: { message: `Unknown RPC ${fn}` } };
      },
      from(_table: string) {
        return {
          update(values: Record<string, unknown>) {
            return {
              async eq(_col: string, _val: unknown) {
                if (typeof values.notified_at === "string") {
                  notifiedAt = values.notified_at;
                }
                return { error: null };
              },
            };
          },
        };
      },
    },
  };
}

Deno.test("concurrent retries for same order must send at most ONE Telegram alert", async () => {
  const db = createMockDb();
  let telegramCalls = 0;

  const handler = createPlaceOrderHandler({
    createSupabase: () => db.client,
    verifyCaptchaFn: async () => ({ ok: true, status: 200, code: "OK" }),
    sendTelegram: async (_text: string) => {
      telegramCalls++;
      await new Promise((r) => setTimeout(r, 40));
      return true;
    },
  });

  const reqId = "00000000-0000-0000-0000-000000000010";
  const [res1, res2] = await Promise.all([
    handler(makeRequest(reqId)),
    handler(makeRequest(reqId)),
  ]);

  assertEquals(res1.status, 200);
  assertEquals(res2.status, 200);
  assertEquals(telegramCalls, 1, "Expected exactly 1 Telegram alert across concurrent retries");
});

Deno.test("failed Telegram send releases claim so retry delivers the alert without losing it", async () => {
  const db = createMockDb();
  let attempts = 0;
  let delivered = 0;

  const handler = createPlaceOrderHandler({
    createSupabase: () => db.client,
    verifyCaptchaFn: async () => ({ ok: true, status: 200, code: "OK" }),
    sendTelegram: async (_text: string) => {
      attempts++;
      if (attempts === 1) return false;
      delivered++;
      return true;
    },
  });

  const reqId = "00000000-0000-0000-0000-000000000010";
  const r1 = await handler(makeRequest(reqId));
  assertEquals(r1.status, 200);
  assertEquals(delivered, 0);

  // Retry after failed Telegram must claim and deliver
  const r2 = await handler(makeRequest(reqId));
  assertEquals(r2.status, 200);
  assertEquals(delivered, 1);

  // Subsequent replay must NOT resend
  const r3 = await handler(makeRequest(reqId));
  assertEquals(r3.status, 200);
  assertEquals(delivered, 1);
  assertEquals(attempts, 2);
});
