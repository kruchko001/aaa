using System.Collections;
using System.Collections.Generic;
using System.Reflection;
using Astra.Rules;

namespace Astra.Net
{
    /// <summary>The names and descriptions of the game data in the player's language. What has no translation yet stays English.</summary>
    public static class Words
    {
        /// <summary>The fields whose texts people read. The same list is in tools/languages.py; all other texts are names for the rules.</summary>
        public static readonly HashSet<string> Read = new() { "name", "text", "info", "bonusInfo", "campaign", "names", "sizes", "of", "title", "study", "says", "greets", "parts" };

        /// <summary>What the server calls this table: the CRC-32 of its bytes.</summary>
        public static string Version(string table)
        {
            uint sum = 0xFFFFFFFF;
            foreach (byte b in System.Text.Encoding.UTF8.GetBytes(table))
            {
                sum ^= b;
                for (int i = 0; i < 8; i++) sum = (sum & 1) != 0 ? sum >> 1 ^ 0xEDB88320 : sum >> 1;
            }
            return (~sum).ToString("x");
        }

        /// <param name="words">English text to its translation.</param>
        public static void Into(Content content, IReadOnlyDictionary<string, string> words) => Walk(content, words, new HashSet<object>());

        private static void Walk(object o, IReadOnlyDictionary<string, string> words, HashSet<object> seen)
        {
            if (o == null || o is string || o.GetType().IsValueType || !seen.Add(o)) return;
            if (o is IEnumerable all)
            {
                foreach (object one in o is IDictionary map ? map.Values : all) Walk(one, words, seen);
                return;
            }
            foreach (FieldInfo f in o.GetType().GetFields(BindingFlags.Public | BindingFlags.Instance))
            {
                object value = f.GetValue(o);
                if (value is string s)
                {
                    if (Read.Contains(f.Name) && words.TryGetValue(s, out string said)) f.SetValue(o, said);
                }
                else if (value is List<string> many)
                {
                    for (int i = 0; i < many.Count && Read.Contains(f.Name); i++)
                        if (words.TryGetValue(many[i], out string said)) many[i] = said;
                }
                else Walk(value, words, seen);
            }
        }
    }
}
