import { expect, test } from "@playwright/test";

const html = "html";

test("acompanha o tema do sistema enquanto não há escolha", async ({
  page,
}) => {
  await page.emulateMedia({ colorScheme: "dark" });
  await page.goto("/catalog");
  await expect(page.locator(html)).toHaveClass(/\bdark\b/);

  await page.emulateMedia({ colorScheme: "light" });
  await expect(page.locator(html)).not.toHaveClass(/\bdark\b/);
});

test("guarda o tema escolhido e o prefere ao do sistema", async ({ page }) => {
  await page.emulateMedia({ colorScheme: "light" });
  await page.goto("/catalog");
  await page.getByRole("button", { name: "Usar tema escuro" }).click();
  await expect(page.locator(html)).toHaveClass(/\bdark\b/);

  await page.reload();
  await expect(page.locator(html)).toHaveClass(/\bdark\b/);
  await expect(
    page.getByRole("button", { name: "Usar tema claro" }),
  ).toBeVisible();
});
