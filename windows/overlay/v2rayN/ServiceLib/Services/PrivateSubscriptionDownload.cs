using System.Net;
using System.Net.Http.Headers;
namespace ServiceLib.Services;

/// <summary>Subscription credentials never leave the original HTTPS origin.</summary>
public static class PrivateSubscriptionDownload
{
    public static bool IsSecure(Uri? uri) => uri is not null && uri.IsAbsoluteUri &&
        uri.Scheme == Uri.UriSchemeHttps && !string.IsNullOrWhiteSpace(uri.Host);

    public static bool SameOrigin(Uri original, Uri next) =>
        IsSecure(original) && IsSecure(next) &&
        original.IdnHost.Equals(next.IdnHost, StringComparison.OrdinalIgnoreCase) && original.Port == next.Port;

    public static bool IsAllowedRedirect(Uri original, Uri next) =>
        SameOrigin(original, next) && (string.IsNullOrEmpty(next.UserInfo) || next.UserInfo == original.UserInfo);

    public static async Task<string?> GetAsync(string url, string? userAgent)
    {
        if (!Uri.TryCreate(url, UriKind.Absolute, out var original) || !IsSecure(original)) return null;
        using var handler = new SocketsHttpHandler { AllowAutoRedirect = false, UseProxy = false,
            UseCookies = false, ConnectTimeout = TimeSpan.FromSeconds(5) };
        using var client = new HttpClient(handler) { Timeout = TimeSpan.FromSeconds(20) };
        using var deadline = new CancellationTokenSource(TimeSpan.FromSeconds(25));
        var current = original;
        try
        {
            for (var n = 0; n < 4; n++)
            {
                using var request = new HttpRequestMessage(HttpMethod.Get, current);
                request.Headers.UserAgent.TryParseAdd(string.IsNullOrWhiteSpace(userAgent) ? "SmartConnect" : userAgent);
                if (!string.IsNullOrEmpty(original.UserInfo))
                    request.Headers.Authorization = new AuthenticationHeaderValue("Basic", Convert.ToBase64String(System.Text.Encoding.UTF8.GetBytes(Uri.UnescapeDataString(original.UserInfo))));
                using var response = await client.SendAsync(request, HttpCompletionOption.ResponseHeadersRead, deadline.Token);
                if ((int)response.StatusCode is >= 300 and < 400)
                {
                    var location = response.Headers.Location;
                    if (location == null || !Uri.TryCreate(current, location, out var next) || !IsAllowedRedirect(original, next)) return null;
                    current = next;
                    continue;
                }
                if (!response.IsSuccessStatusCode) return null;
                const int max = 24 * 1024 * 1024;
                if (response.Content.Headers.ContentLength > max) return null;
                using var stream = await response.Content.ReadAsStreamAsync(deadline.Token);
                using var output = new MemoryStream();
                var buffer = new byte[8192];
                int count;
                while ((count = await stream.ReadAsync(buffer.AsMemory(), deadline.Token)) > 0)
                {
                    if (output.Length + count > max) return null;
                    output.Write(buffer, 0, count);
                }
                return System.Text.Encoding.UTF8.GetString(output.ToArray());
            }
        }
        catch (Exception ex)
        {
            Logging.SaveLog("Subscription download rejected or failed: " + ex.GetType().Name);
        }
        return null;
    }
}
