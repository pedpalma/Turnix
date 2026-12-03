import AxeBuilder from "@axe-core/playwright";
import { expect, test } from "@playwright/test";

for (const colorScheme of ["light", "dark"] as const) {
  test.describe(`tema ${colorScheme}`, () => {
    test.use({ colorScheme });

    for (const path of ["/", "/catalog"]) {
      test(`${path} não tem problemas de acessibilidade`, async ({ page }) => {
        await page.goto(path);
        const { violations } = await new AxeBuilder({ page }).analyze();
        expect(violations).toEqual([]);
      });
    }

    test("a janela aberta não tem problemas de acessibilidade", async ({
      page,
    }) => {
      await page.emulateMedia({ reducedMotion: "reduce" });
      await page.goto("/catalog");
      await page.getByRole("button", { name: "Abrir janela" }).click();
      await expect(page.getByRole("dialog")).toBeVisible();
      const { violations } = await new AxeBuilder({ page })
        .include('[role="dialog"]')
        .analyze();
      expect(violations).toEqual([]);
    });
  });
}

test("a página inicial mostra o logo com o nome do sistema", async ({
  page,
}) => {
  await page.goto("/");
  await expect(page).toHaveTitle("Turnix");
  await expect(page.getByRole("img", { name: "Turnix" })).toBeVisible();
});

test("a página cabe na largura da tela", async ({ page }) => {
  await page.goto("/catalog");
  const overflow = await page.evaluate(
    () => document.documentElement.scrollWidth - window.innerWidth,
  );
  expect(overflow).toBeLessThanOrEqual(0);
});

test("a janela abre e fecha pelo teclado e devolve o foco", async ({
  page,
}) => {
  await page.goto("/catalog");
  const trigger = page.getByRole("button", { name: "Abrir janela" });
  await trigger.focus();
  await page.keyboard.press("Enter");
  await expect(
    page.getByRole("dialog", { name: "Publicar o mês?" }),
  ).toBeVisible();

  await page.keyboard.press("Escape");
  await expect(page.getByRole("dialog")).toBeHidden();
  await expect(trigger).toBeFocused();
});

test("o campo com erro anuncia a mensagem", async ({ page }) => {
  await page.goto("/catalog");
  const field = page.getByRole("textbox", { name: "Nome" });
  await expect(field).toHaveAttribute("aria-invalid", "true");
  await expect(field).toHaveAccessibleDescription(
    "Já existe uma pessoa com este nome.",
  );
});
