import { expect, test } from "@playwright/test";

test("o site repassa os pedidos de /api e devolve a resposta", async ({
  request,
}) => {
  const response = await request.post("/api/v1/auth/login?a=1", {
    headers: { Origin: "http://localhost:3000", Cookie: "session=atual" },
    data: { username: "ana.souza" },
  });
  expect(response.status()).toBe(418);
  expect(response.headers()["set-cookie"]).toBe(
    "session=nova; Path=/api; HttpOnly",
  );
  expect(await response.json()).toEqual({
    method: "POST",
    url: "/api/v1/auth/login?a=1",
    body: '{"username":"ana.souza"}',
    origin: "http://localhost:3000",
    cookie: "session=atual",
  });
});
