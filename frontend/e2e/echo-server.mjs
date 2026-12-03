import { createServer } from "node:http";

/** Fica no lugar da API e devolve o pedido recebido, para conferir o repasse feito pelo site. */
createServer(async (request, response) => {
  let body = "";
  for await (const chunk of request) {
    body += chunk;
  }
  response.writeHead(request.url === "/" ? 200 : 418, {
    "Content-Type": "application/json",
    "Set-Cookie": "session=nova; Path=/api; HttpOnly",
  });
  const { method, url, headers } = request;
  response.end(
    JSON.stringify({
      method,
      url,
      body,
      origin: headers.origin,
      cookie: headers.cookie,
    }),
  );
}).listen(Number(process.env.PORT), "127.0.0.1");
