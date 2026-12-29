package com.geezee.api.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.view.RedirectView;

/**
 * Swagger UI at {@code /docs}. Springdoc webjars break when served through API Gateway + Lambda
 * (minified JS fails to parse); UI assets load from a CDN instead.
 */
@Controller
@ConditionalOnProperty(prefix = "geezee.openapi", name = "enabled", havingValue = "true", matchIfMissing = true)
class DocsController {

    private static final String SWAGGER_UI_HTML = """
            <!DOCTYPE html>
            <html lang="en">
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width, initial-scale=1" />
              <title>Geezee API</title>
              <link rel="stylesheet" href="https://cdn.jsdelivr.net/npm/swagger-ui-dist@5.18.2/swagger-ui.css" />
            </head>
            <body>
              <div id="swagger-ui"></div>
              <script src="https://cdn.jsdelivr.net/npm/swagger-ui-dist@5.18.2/swagger-ui-bundle.js" crossorigin="anonymous"></script>
              <script src="https://cdn.jsdelivr.net/npm/swagger-ui-dist@5.18.2/swagger-ui-standalone-preset.js" crossorigin="anonymous"></script>
              <script>
                window.onload = function () {
                  window.ui = SwaggerUIBundle({
                    url: '/docs/openapi.json',
                    dom_id: '#swagger-ui',
                    deepLinking: true,
                    persistAuthorization: true,
                    presets: [SwaggerUIBundle.presets.apis, SwaggerUIStandalonePreset],
                    plugins: [SwaggerUIBundle.plugins.DownloadUrl],
                    layout: 'StandaloneLayout',
                  });
                };
              </script>
            </body>
            </html>
            """;

    @GetMapping(value = {"/docs", "/docs/"}, produces = MediaType.TEXT_HTML_VALUE)
    @ResponseBody
    String docs() {
        return SWAGGER_UI_HTML;
    }

    @GetMapping({"/swagger-ui", "/swagger-ui/", "/swagger-ui/index.html"})
    RedirectView legacySwaggerUi() {
        return new RedirectView("/docs");
    }
}