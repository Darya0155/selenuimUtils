
package com.arya;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Scanner;

import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.Select;
import org.openqa.selenium.support.ui.WebDriverWait;

public class Main {
    private static final Duration WAIT_TIMEOUT = Duration.ofSeconds(20);

    private final WebDriver driver;
    private final WebDriverWait wait;

    private Main(WebDriver driver) {
        this.driver = driver;
        this.wait = new WebDriverWait(driver, WAIT_TIMEOUT);
    }

    public static void main(String[] args) throws IOException {
        Path configPath = args.length == 0 ? null : Path.of(args[0]);
        WebDriver driver = new ChromeDriver();
        try {
            new Main(driver).run(configPath);
        } finally {
            driver.quit();
        }
    }

    private void run(Path configPath) throws IOException {
        var steps = readConfiguredSteps(configPath);

        try (Scanner scanner = new Scanner(System.in)) {
            for (CSVUtils.AutomationStep step : steps) {
                System.out.printf("Step %d: %s (%s)%n",
                        step.rowNumber(), step.name(), step.action());
                execute(step, scanner);
            }
        }
    }

    private static List<CSVUtils.AutomationStep> readConfiguredSteps(Path configPath)
            throws IOException {
        if (configPath != null) {
            return CSVUtils.readSteps(configPath);
        }
        InputStream resource = Main.class.getResourceAsStream("/steps.csv");
        return resource != null
                ? CSVUtils.readSteps(resource)
                : CSVUtils.readSteps(defaultConfig());
    }

    private static Path defaultConfig() throws IOException {
        Path moduleConfig = Path.of("selenuim_automation/src/main/resources/steps.csv");
        if (Files.isRegularFile(moduleConfig)) {
            return moduleConfig;
        }
        Path localConfig = Path.of("src/main/resources/steps.csv");
        if (Files.isRegularFile(localConfig)) {
            return localConfig;
        }
        throw new IOException("Could not find steps.csv. Pass its path as the first argument.");
    }

    private void execute(CSVUtils.AutomationStep step, Scanner scanner) {
        switch (step.action()) {
            case "open" -> driver.get(resolveValue(step.value()));
            case "type" -> {
                WebElement element = wait.until(
                        ExpectedConditions.visibilityOfElementLocated(locator(step)));
                element.clear();
                element.sendKeys(resolveValue(step.value()));
            }
            case "click" -> wait.until(
                    ExpectedConditions.elementToBeClickable(locator(step))).click();
            case "selectbyvalue" -> {
                WebElement element = wait.until(
                        ExpectedConditions.elementToBeClickable(locator(step)));
                new Select(element).selectByValue(resolveValue(step.value()));
            }
            case "wait" -> wait.until(
                    ExpectedConditions.visibilityOfElementLocated(locator(step)));
            case "waitenabled" -> wait.until(
                    ExpectedConditions.elementToBeClickable(locator(step)));
            case "pause" -> {
                System.out.println(step.value());
                System.out.println("Press ENTER to continue.");
                scanner.nextLine();
            }
            default -> throw new IllegalArgumentException("CSV row " + step.rowNumber()
                    + " has unsupported action '" + step.action() + "'.");
        }
    }

    private By locator(CSVUtils.AutomationStep step) {
        if (step.locator().isBlank()) {
            throw new IllegalArgumentException("CSV row " + step.rowNumber()
                    + " needs a locator for action '" + step.action() + "'.");
        }
        return switch (step.locatorType()) {
            case "id" -> By.id(step.locator());
            case "name" -> By.name(step.locator());
            case "css", "cssselector" -> By.cssSelector(step.locator());
            case "xpath" -> By.xpath(step.locator());
            case "classname" -> By.className(step.locator());
            case "tagname" -> By.tagName(step.locator());
            case "linktext" -> By.linkText(step.locator());
            case "partiallinktext" -> By.partialLinkText(step.locator());
            default -> throw new IllegalArgumentException("CSV row " + step.rowNumber()
                    + " has unsupported locatorType '" + step.locatorType() + "'.");
        };
    }

    private static String resolveValue(String value) {
        if (value.startsWith("${ENV:") && value.endsWith("}")) {
            String name = value.substring(6, value.length() - 1);
            String environmentValue = System.getenv(name);
            if (environmentValue == null || environmentValue.isBlank()) {
                throw new IllegalArgumentException(
                        "Required environment variable '" + name + "' is not set.");
            }
            return environmentValue;
        }
        return value;
    }
}
