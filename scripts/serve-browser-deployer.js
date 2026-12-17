"use strict";

const http = require("http");
const fs = require("fs");
const path = require("path");

const PORT = process.env.DEPLOYER_PORT || 3000;
const BASE_DIR = path.join(__dirname, "../deployment/mainnet-preparation/browser-deployment");

const MIME_TYPES = {
  ".html": "text/html; charset=utf-8",
  ".js": "application/javascript; charset=utf-8",
  ".json": "application/json; charset=utf-8",
  ".css": "text/css; charset=utf-8"
};

const server = http.createServer((req, res) => {
  let reqPath = req.url.split("?")[0];
  if (reqPath === "/" || reqPath === "") reqPath = "/index.html";

  const filePath = path.join(BASE_DIR, reqPath);

  // Security check: ensure path is within BASE_DIR
  if (!filePath.startsWith(BASE_DIR)) {
    res.writeHead(403);
    res.end("Forbidden");
    return;
  }

  fs.readFile(filePath, (err, content) => {
    if (err) {
      if (err.code === "ENOENT") {
        res.writeHead(404, { "Content-Type": "text/plain" });
        res.end("404 Not Found");
      } else {
        res.writeHead(500, { "Content-Type": "text/plain" });
        res.end("500 Internal Server Error");
      }
      return;
    }

    const ext = path.extname(filePath).toLowerCase();
    const contentType = MIME_TYPES[ext] || "application/octet-stream";
    res.writeHead(200, {
      "Content-Type": contentType,
      "Cache-Control": "no-store, no-cache, must-revalidate, max-age=0",
      "Pragma": "no-cache",
      "Expires": "0"
    });
    res.end(content);
  });
});

server.listen(PORT, "0.0.0.0", () => {
  console.log(`================================================================`);
  console.log(`   JAP ID v2.2 — UNISWAP WALLET DEPLOYMENT DAPP RUNNING         `);
  console.log(`================================================================`);
  console.log(`Local Access URL:   http://localhost:${PORT}`);
  console.log(`Network / Mobile:   Open in Uniswap Wallet DApp Browser`);
  console.log(`Serving Directory:  ${BASE_DIR}`);
  console.log(`Chain ID Enforced:  137 (Polygon Mainnet)`);
  console.log(`Authorized Wallet:  0xaD219C62746EFfde793D5571520C5badee5B6eC2`);
  console.log(`================================================================`);
});
